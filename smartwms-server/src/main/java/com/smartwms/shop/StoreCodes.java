package com.smartwms.shop;

import com.smartwms.common.Rule;
import com.smartwms.mapper.Db;
import jakarta.validation.constraints.*;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.*;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class StoreCodes {

  private final Db db;
  private final OtpDelivery delivery;
  private final StringRedisTemplate redis;
  private final SecureRandom random = new SecureRandom();

  @Value("${wms.prefix}")
  private String prefix;

  @Value("${wms.secret}")
  private String secret;

  public record Request(
    @NotBlank @Size(max = 260) String identifier,
    @NotBlank @Pattern(regexp = "register|login|reset|bind") String purpose
  ) {}

  public record Sent(int retryAfter, String preview) {}

  record Contact(long id, String proof) {}

  private static final DefaultRedisScript<Long> RATE = new DefaultRedisScript<>(
    """
    local n=redis.call('incr',KEYS[1])
    if n==1 then redis.call('expire',KEYS[1],ARGV[1]) end
    return n
    """,
    Long.class
  );
  // Compare and consume under one Redis lock. Wrong guesses keep the original deadline.
  private static final DefaultRedisScript<Long> VERIFY = new DefaultRedisScript<>(
    """
    local stored=redis.call('get',KEYS[1])
    if not stored then return 0 end
    if stored==ARGV[1] then
      redis.call('del',KEYS[1],KEYS[2])
      return 1
    end
    local n=redis.call('incr',KEYS[2])
    if n==1 then redis.call('expire',KEYS[2],300) end
    if n>=5 then redis.call('del',KEYS[1],KEYS[2]) end
    return 0
    """,
    Long.class
  );

  private String mac(String value) {
    try {
      Mac h = Mac.getInstance("HmacSHA256");
      h.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
      return HexFormat.of().formatHex(h.doFinal(("store-otp|" + value).getBytes(StandardCharsets.UTF_8)));
    } catch (java.security.GeneralSecurityException ex) {
      throw new IllegalStateException(ex);
    }
  }

  private void limit(String name, int max, int seconds) {
    Long n = redis.execute(RATE, List.of(prefix + "otp:rate:" + name), String.valueOf(seconds));
    if (n == null || n > max) throw new Rule(429, "验证码请求过于频繁，请稍后再试");
  }

  private String key(String to, String purpose, String scope) {
    return prefix + "otp:" + mac(purpose + "|" + scope + "|" + to + "|" + delivery.preview(to));
  }

  private Contact contact(String to, boolean lock) {
    var rows = db.rows(
      """
      select a.id,v.proof_id,v.preview,coalesce(s.revision,0) revision
      from store_identity i join store_verification v on v.identifier=i.identifier
      join store_account a on a.id=i.account_id join customer c on c.id=a.customer_id
      left join store_password_epoch s on s.account_id=a.id
      where i.identifier=? and i.kind='email' and c.enabled=1
      """ + (lock ? " for update" : ""),
      to
    );
    if (rows.isEmpty()) return null;
    var r = rows.get(0);
    if (delivery.preview(to) != Boolean.TRUE.equals(r.get("preview"))) return null;
    return new Contact(Db.n(r, "id"), r.get("proof_id") + ":" + r.get("revision"));
  }

  public Sent send(Request form, Long owner, String address) {
    String to = LoginIds.mailbox(form.identifier);
    String purpose = form.purpose;
    Rule.check(purpose.equals("bind") == (owner != null), "验证码用途无效");
    boolean preview = delivery.preview(to);
    if (preview) Rule.allow(
      address.equals("127.0.0.1") || address.equals("0:0:0:0:0:0:0:1") || address.equals("::1")
    );
    else delivery.requireChannel();
    String target = mac(to);
    limit("ip:" + mac(address), 40, 600);
    String throttle = prefix + "otp:cooldown:" + purpose + ":" + target;
    if (
      !Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(throttle, "1", Duration.ofSeconds(60)))
    ) throw new Rule(429, "请等待 60 秒后再获取验证码");
    limit("hour:" + target, 10, 3600);
    limit("day:" + target, 20, 86400);
    String scope = "";
    if (purpose.equals("login") || purpose.equals("reset")) {
      var contact = contact(to, false);
      if (contact == null) return new Sent(60, null);
      scope = contact.proof;
    } else {
      checkAvailable(to, owner);
      if (owner != null) scope = owner.toString();
    }
    String code = String.format(Locale.ROOT, "%06d", random.nextInt(1000000));
    String key = key(to, purpose, scope);
    redis.delete(key + ":errors");
    redis.opsForValue().set(key, mac(key + code), Duration.ofMinutes(5));
    if (!preview) try {
      delivery.deliver(to, code, purpose);
    } catch (Rule ex) {
      redis.delete(key);
      throw ex;
    }
    return new Sent(60, preview ? code : null);
  }

  void checkAvailable(String to, Long owner) {
    var rows = db.rows("select account_id,kind from store_identity where identifier=?", to);
    if (
      !rows.isEmpty() &&
      (owner == null || Db.n(rows.get(0), "account_id") != owner || "username".equals(rows.get(0).get("kind")))
    ) throw new Rule(409, "该" + (to.contains("@") ? "邮箱" : "手机号") + "已被使用");
  }

  private void consume(String to, String purpose, String scope, String code) {
    Rule.check(code != null && code.matches("[0-9]{6}"), "请输入 6 位验证码");
    String key = key(to, purpose, scope);
    Rule.check(
      Long.valueOf(1).equals(redis.execute(VERIFY, List.of(key, key + ":errors"), mac(key + code))),
      "验证码错误或已过期，请重新获取"
    );
  }

  long authenticate(String input, String purpose, String code) {
    String to = LoginIds.mailbox(input);
    Contact contact = contact(to, true);
    Rule.check(contact != null, "验证码错误或已过期，请重新获取");
    consume(to, purpose, contact.proof, code);
    return contact.id;
  }

  void verifyNew(String to, Long owner, String code) {
    checkAvailable(to, owner);
    consume(to, owner == null ? "register" : "bind", owner == null ? "" : owner.toString(), code);
  }

  void mark(String to) {
    db.run(
      "insert into store_verification(identifier,proof_id,preview) values(?,?,?)",
      to,
      UUID.randomUUID().toString(),
      delivery.preview(to)
    );
  }

  boolean verified(String to, Object flag) {
    return flag != null && delivery.preview(to) == Boolean.TRUE.equals(flag);
  }
}
