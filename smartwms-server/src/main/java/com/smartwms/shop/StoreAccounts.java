package com.smartwms.shop;

import com.smartwms.common.Rule;
import com.smartwms.mapper.Db;
import com.smartwms.security.Auth;
import com.smartwms.service.Avatars;
import com.smartwms.service.Cache;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.constraints.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class StoreAccounts {

  private final Db db;
  private final Cache cache;
  private final Avatars avatars;
  private final StoreCodes codes;

  public record CodeLogin(
    @NotBlank @Size(max = 260) String identifier,
    @NotBlank @Pattern(regexp = "[0-9]{6}") String code
  ) {}

  public record Reset(
    @NotBlank @Size(max = 260) String identifier,
    @NotBlank @Pattern(regexp = "[0-9]{6}") String code,
    @NotBlank @Size(min = 8, max = 72) String password
  ) {}

  public record Credentials(
    @Size(max = 260) String identifier,
    @Size(max = 6) String code,
    @Size(max = 260) String username,
    @Size(max = 32) String phone,
    @Size(max = 260) String email,
    @NotBlank @Size(min = 8, max = 72) String password,
    @Size(max = 60) String name
  ) {}

  public record Login(
    @Size(max = 60) String name,
    @Size(max = 260) String identifier,
    @Size(max = 260) String username,
    @Size(max = 32) String phone,
    @Size(max = 260) String email,
    @NotBlank @Size(min = 8, max = 72) String password
  ) {}

  public record Buyer(long id, long customerId, String username, String name) {}

  public record Address(
    Long id,
    @NotBlank @Size(max = 60) String recipient,
    @NotBlank @Pattern(regexp = "[+0-9 ()-]{6,24}") String phone,
    @NotBlank @Size(max = 200) String address,
    Boolean preferred
  ) {}

  public record Profile(
    @NotBlank @Size(max = 60) String name,
    @Pattern(regexp = "[a-zA-Z0-9_.-]{3,40}") String username,
    @Size(max = 32) String phone,
    @Size(max = 260) String email,
    @Size(max = 6) String emailCode,
    @Size(max = 72) String currentPassword,
    @Size(max = 350000) String avatar
  ) {}

  public record ProfileView(
    long id,
    long customerId,
    String username,
    String name,
    String avatar,
    String phone,
    String email,
    boolean phoneVerified,
    boolean emailVerified
  ) {}

  private void validatePassword(String password) {
    Rule.check(password.getBytes(StandardCharsets.UTF_8).length <= 72, "密码最长 72 字节");
  }

  private void bind(long id, String kind, String value) {
    if (value == null) return;
    db.run("delete from store_identity where account_id=? and kind=?", id, kind);
    if (value.isEmpty()) return;
    try {
      db.run("insert into store_identity(identifier,account_id,kind) values(?,?,?)", value, id, kind);
      if ("email".equals(kind)) codes.mark(value);
    } catch (DuplicateKeyException ex) {
      String label = switch (kind) {
        case "phone" -> "手机号";
        case "email" -> "邮箱";
        default -> "账号";
      };
      throw new Rule(409, "该" + label + "已被使用");
    }
  }

  @Transactional
  public Object register(Credentials f) {
    validatePassword(f.password);
    var ids = LoginIds.registration(f.identifier, f.username, f.phone, f.email);
    String username = ids.username();
    Rule.check(f.name != null && !f.name.isBlank(), "请填写姓名或企业名称");
    if (db.num("select count(*) from store_identity where identifier=?", username) > 0) throw new Rule(
      409,
      "该账号已被使用"
    );
    if (ids.phone() != null) codes.checkAvailable(ids.phone(), null);
    if (ids.email() != null) codes.verifyNew(ids.email(), null, f.code);
    long customer = db.insert(
      "insert into customer(code,name,kind) values(?,?,'线上客户')",
      "WEB-" + UUID.randomUUID(),
      f.name.strip()
    );
    long id;
    try {
      id = db.insert(
        "insert into store_account(customer_id,username,password_hash,display_name) values(?,?,?,?)",
        customer,
        username,
        Auth.PASSWORD.encode(f.password),
        f.name.strip()
      );
    } catch (DuplicateKeyException ex) {
      throw new Rule(409, "该账号已注册");
    }
    bind(id, "username", username);
    bind(id, "phone", ids.phone());
    bind(id, "email", ids.email());
    cache.invalidate("data");
    return session(id);
  }

  @Transactional
  public Object codeLogin(CodeLogin f) {
    return session(codes.authenticate(f.identifier, "login", f.code));
  }

  @Transactional
  public void reset(Reset f) {
    validatePassword(f.password);
    long id = codes.authenticate(f.identifier, "reset", f.code);
    db.run("update store_account set password_hash=? where id=?", Auth.PASSWORD.encode(f.password), id);
    db.run(
      "insert into store_password_epoch(account_id,revision) values(?,1) on duplicate key update revision=revision+1",
      id
    );
  }

  @Transactional
  public Object login(Login f) {
    validatePassword(f.password);
    var supplied = java.util.stream.Stream.of(f.identifier, f.username, f.phone, f.email)
      .filter(Objects::nonNull)
      .toList();
    Rule.check(f.email == null && supplied.size() == 1, "请输入账号或手机号，邮箱请使用验证码登录");
    String key = LoginIds.normalize(supplied.get(0));
    var users = db.rows(
      "select a.id,a.password_hash from store_identity i join store_account a on a.id=i.account_id where i.identifier=? for update",
      key
    );
    if (
      users.isEmpty() || !Auth.PASSWORD.matches(f.password, users.get(0).get("password_hash").toString())
    ) throw new Rule(401, "账号或密码错误");
    return session(Db.n(users.get(0), "id"));
  }

  private Object session(long id) {
    Buyer buyer = buyer(id);
    if (buyer == null) throw new Rule(403, "该客户已停用");
    String token = "shop_" + UUID.randomUUID().toString().replace("-", "");
    long revision = db.num("select coalesce(max(revision),0) from store_password_epoch where account_id=?", id);
    cache.save("buyer:" + token, id + ":" + revision, 28800);
    return Map.of("token", token, "buyer", buyer);
  }

  private Buyer buyer(long id) {
    return buyer(id, null);
  }

  private Buyer buyer(long id, Long revision) {
    var rows = db.rows(
      "select a.id,a.username,a.display_name,a.customer_id from store_account a join customer c on c.id=a.customer_id left join store_password_epoch s on s.account_id=a.id where a.id=? and c.enabled=1 and (? is null or coalesce(s.revision,0)=?)",
      id,
      revision,
      revision
    );
    if (rows.isEmpty()) return null;
    var r = rows.get(0);
    return new Buyer(
      id,
      Db.n(r, "customer_id"),
      r.get("username").toString(),
      r.get("display_name").toString()
    );
  }

  public Buyer authenticate(String token, HttpServletRequest request) {
    if (!token.matches("shop_[a-f0-9]{32}")) return null;
    String id = cache.read("buyer:" + token);
    if (id == null) return null;
    request.setAttribute("storeKey", "buyer:" + token);
    String[] parts = id.split(":");
    return buyer(Long.parseLong(parts[0]), parts.length == 1 ? 0L : Long.parseLong(parts[1]));
  }

  public void logout(String key) {
    cache.forget(key);
  }

  public ProfileView profile(Buyer b) {
    var rows = db.rows("select jpeg from store_avatar where account_id=?", b.id());
    var avatar = rows.isEmpty() ? null : AvatarImage.url((byte[]) rows.get(0).get("jpeg"));
    var contacts = new HashMap<String, String>();
    var verified = new HashSet<String>();
    for (var r : db.rows(
      "select i.kind,i.identifier,v.preview from store_identity i left join store_verification v on v.identifier=i.identifier where i.account_id=?",
      b.id()
    )) {
      if (codes.verified(r.get("identifier").toString(), r.get("preview"))) verified.add(
        r.get("kind").toString()
      );
      contacts.put(r.get("kind").toString(), r.get("identifier").toString());
    }
    return new ProfileView(
      b.id(),
      b.customerId(),
      b.username(),
      b.name(),
      avatar,
      contacts.get("phone"),
      contacts.get("email"),
      verified.contains("phone"),
      verified.contains("email")
    );
  }

  @Transactional
  public ProfileView update(long id, Profile f) {
    var row = db.one("select username,password_hash from store_account where id=? for update", id);
    String old = row.get("username").toString();
    String username = f.username == null ? old : f.username.toLowerCase(Locale.ROOT);
    if (!username.equals(old) || f.phone != null || f.email != null) {
      Rule.check(
        f.currentPassword != null &&
          f.currentPassword.getBytes(StandardCharsets.UTF_8).length <= 72 &&
          Auth.PASSWORD.matches(f.currentPassword, row.get("password_hash").toString()),
        "请核对当前密码"
      );
    }
    Rule.check(username.equals(old) || !LoginIds.isMobile(username), "请在手机号栏填写手机号");
    String phone = f.phone == null || f.phone.isEmpty() ? f.phone : LoginIds.mobile(f.phone);
    String email = f.email == null || f.email.isEmpty() ? f.email : LoginIds.mailbox(f.email);
    if (phone != null && !phone.isEmpty()) codes.checkAvailable(phone, id);
    if (email != null && !email.isEmpty()) codes.checkAvailable(email, id);
    if (email != null && !email.isEmpty()) codes.verifyNew(email, id, f.emailCode);
    try {
      db.run(
        "update store_account set display_name=?,username=?,updated_at=current_timestamp where id=?",
        f.name.strip(),
        username,
        id
      );
    } catch (DuplicateKeyException e) {
      throw new Rule(409, "该登录账号已被使用，请换一个");
    }
    if (!username.equals(old)) bind(id, "username", username);
    bind(id, "phone", phone);
    bind(id, "email", email);
    // Omission keeps the current avatar. An empty string explicitly removes it.
    if (f.avatar != null) avatars.saveBuyer(id, f.avatar);
    return profile(buyer(id));
  }

  public Object addresses(long id) {
    return db.rows(
      "select id,recipient,phone,address,is_default preferred from store_address where account_id=? order by is_default desc,id desc",
      id
    );
  }

  private void lock(long id) {
    db.one("select id from store_account where id=? for update", id);
  }

  @Transactional
  public long saveAddress(long id, Address a) {
    lock(id);
    Rule.check(a.phone.replaceAll("[^0-9]", "").length() >= 6, "联系电话无效");
    if (Boolean.TRUE.equals(a.preferred)) db.run(
      "update store_address set is_default=0 where account_id=?",
      id
    );
    if (a.id == null) {
      long count = db.num("select count(*) from store_address where account_id=?", id);
      Rule.check(count < 30, "最多保存 30 个收货地址");
      return db.insert(
        "insert into store_address(account_id,recipient,phone,address,is_default) values(?,?,?,?,?)",
        id,
        a.recipient.strip(),
        a.phone.strip(),
        a.address.strip(),
        Boolean.TRUE.equals(a.preferred) || count == 0
      );
    }
    Rule.check(
      db.run(
        "update store_address set recipient=?,phone=?,address=?,is_default=coalesce(?,is_default) where account_id=? and id=?",
        a.recipient.strip(),
        a.phone.strip(),
        a.address.strip(),
        a.preferred,
        id,
        a.id
      ) == 1,
      "地址不存在"
    );
    ensureDefault(id, a.id);
    return a.id;
  }

  // The account row lock serializes edits and removals for a single address book.
  private void ensureDefault(long id, long lastChoice) {
    if (db.num("select count(*) from store_address where account_id=? and is_default=1", id) == 0) db.run(
      "update store_address set is_default=1 where account_id=? order by (id=?) asc,id desc limit 1",
      id,
      lastChoice
    );
  }

  @Transactional
  public void remove(long id, long address) {
    lock(id);
    Rule.check(db.run("delete from store_address where account_id=? and id=?", id, address) == 1, "地址不存在");
    ensureDefault(id, address);
  }
}
