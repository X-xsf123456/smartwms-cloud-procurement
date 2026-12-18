package com.smartwms.security;

import com.smartwms.common.Rule;
import com.smartwms.mapper.Db;
import com.smartwms.service.Cache;
import io.jsonwebtoken.*;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class Auth {

  private final Db db;
  private final Cache cache;
  public static final BCryptPasswordEncoder PASSWORD = new BCryptPasswordEncoder();

  @Value("${wms.secret}")
  private String secret;

  private javax.crypto.SecretKey key() {
    return Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
  }

  private String revision(long id) {
    return id + ":" + cache.read("epoch:acl") + ":" + cache.read("epoch:user-" + id);
  }

  private Actor actor(long id) {
    return cache.cached("identities", revision(id), Actor.class, 60, () -> {
      var row = db.one(
        """
        select u.username,u.name,r.code,r.id role_id from sys_user u join sys_user_role ur on ur.user_id=u.id
        join sys_role r on r.id=ur.role_id where u.enabled=1 and r.enabled=1 and u.id=?
        """,
        id
      );
      var perms = db.rows(
        "select p.code from sys_permission p join sys_role_permission rp on rp.permission_id=p.id where p.enabled=1 and rp.role_id=?",
        row.get("role_id")
      );
      var wh = db.rows("select warehouse_id from sys_user_warehouse where user_id=?", id);
      return new Actor(
        id,
        (String) row.get("username"),
        (String) row.get("name"),
        (String) row.get("code"),
        perms
          .stream()
          .map(p -> p.get("code").toString())
          .toList(),
        wh
          .stream()
          .map(w -> Db.n(w, "warehouse_id"))
          .toList()
      );
    });
  }

  public Object login(String username, String password) {
    Rule.check(password.getBytes(StandardCharsets.UTF_8).length <= 72, "密码长度超限");
    var rows = db.rows(
      "select u.id,u.password from sys_user u join sys_user_role ur on ur.user_id=u.id join sys_role r on r.id=ur.role_id where u.username=? and u.enabled=1 and r.enabled=1",
      username
    );
    boolean valid = !rows.isEmpty() && PASSWORD.matches(password, (String) rows.get(0).get("password"));
    db.run(
      "insert into sys_login_log(username,module,action,success) values (?,'auth','login',?)",
      username,
      valid
    );
    if (!valid) throw new Rule(401, "账户或密码错误，或账户已停用");
    long id = Db.n(rows.get(0), "id");
    var user = actor(id);
    String sid = UUID.randomUUID().toString();
    String token = Jwts.builder()
      .subject("" + id)
      .id(sid)
      .expiration(new Date(System.currentTimeMillis() + 28800000))
      .signWith(key())
      .compact();
    cache.save("session:" + sid, revision(id), 28800);
    return Map.of("user", user, "token", token);
  }

  public Actor authenticate(String token, jakarta.servlet.http.HttpServletRequest request) {
    var claims = Jwts.parser().verifyWith(key()).build().parseSignedClaims(token).getPayload();
    String session = "session:" + claims.getId();
    if (!revision(Long.parseLong(claims.getSubject())).equals(cache.read(session))) return null;
    request.setAttribute("session", session);
    return actor(Long.parseLong(claims.getSubject()));
  }
}
