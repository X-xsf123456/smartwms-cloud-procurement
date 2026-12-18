package com.smartwms.service;

import static com.smartwms.common.Rule.*;
import static com.smartwms.security.Actor.me;

import com.smartwms.dto.Forms.*;
import com.smartwms.mapper.Db;
import com.smartwms.security.*;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class Masters {

  private final Db db;
  private final Cache cache;
  static final Map<String, String> TABLES = Map.of(
    "product",
    "product",
    "warehouse",
    "warehouse",
    "customer",
    "customer",
    "supplier",
    "supplier",
    "category",
    "product_category"
  );

  private String nullable(String s) {
    return s == null || s.isBlank() ? null : s.strip();
  }

  @Transactional
  public long save(String type, Long id, Master m) {
    me().need(type.equals("warehouse") ? "system" : "master");
    check(TABLES.containsKey(type), "资料类型错误");
    var table = TABLES.get(type);
    if (id != null) {
      if (type.equals("warehouse")) me().warehouse(id);
      db.one("select id from " + table + " where id=? for update", id);
      Recycling.active(db, type, id);
    }
    var fields = new LinkedHashMap<String, Object>();
    fields.put("code", m.code().strip());
    fields.put("name", m.name().strip());
    fields.put("enabled", m.enabled());
    fields.put("remark", m.remark());
    switch (type) {
      case "product" -> {
        check(
          m.unit() != null && !m.unit().isBlank() && m.cost() != null && m.price() != null,
          "请填写单位、采购价和售价"
        );
        check(
          !db
            .rows("select id from product_category where enabled=1 and id=? for share", m.category_id())
            .isEmpty(),
          "请选择已启用分类"
        );
        check(
          nullable(m.image()) == null || m.image().matches("https?://.+"),
          "图片地址应以 http 或 https 开头"
        );
        fields.put("category_id", m.category_id());
        fields.put("barcode", nullable(m.barcode()));
        fields.put("unit", m.unit());
        fields.put("spec", m.spec());
        fields.put("image", nullable(m.image()));
        fields.put("cost", m.cost());
        fields.put("price", m.price());
      }
      case "category" -> {
        var parents = new HashMap<Long, Long>();
        for (var row : db.rows("select id,parent_id from product_category order by id for update"))
          parents.put(Db.n(row, "id"), (Long) row.get("parent_id"));
        for (Long p = m.parent_id(); p != null; p = parents.get(p)) check(
          parents.containsKey(p) && !p.equals(id),
          "父分类无效或产生循环"
        );
        if (m.parent_id() != null) Recycling.active(db, "category", m.parent_id());
        fields.put("parent_id", m.parent_id());
      }
      default -> {
        fields.put("phone", m.phone());
        fields.put("address", m.address());
        fields.put("contact", m.contact());
        if (type.equals("supplier")) fields.put("credit_code", nullable(m.credit_code()));
        else fields.put("kind", m.kind());
        if (type.equals("warehouse")) fields.put("capacity", m.capacity());
      }
    }
    if (id == null) return db.insert(
      "insert into " +
        table +
        " (" +
        String.join(",", fields.keySet()) +
        ") values (" +
        String.join(",", Collections.nCopies(fields.size(), "?")) +
        ")",
      fields.values().toArray()
    );
    var args = new ArrayList<>(fields.values());
    args.add(id);
    check(
      db.run(
        "update " + table + " set " + String.join("=?,", fields.keySet()) + "=? where id=?",
        args.toArray()
      ) == 1,
      "记录不存在"
    );
    return id;
  }

  @Transactional
  public int importProducts(List<Master> rows) {
    check(!rows.isEmpty() && rows.size() <= 500, "一次导入 1 至 500 条商品");
    rows.forEach(m -> save("product", null, m));
    return rows.size();
  }

  @Transactional
  public long user(Long id, Account a) {
    me().need("system");
    check(
      id == null || id != me().id() || (a.enabled() && a.role_id() == 1),
      "不能停用自己或撤销自己的管理权限"
    );
    if (id != null) {
      db.one("select id from sys_user where id=? for update", id);
      Recycling.active(db, "users", id);
    }
    db.one("select id from sys_role where id=? and enabled=1 for share", a.role_id());
    for (long wh : a.warehouses()) {
      me().warehouse(wh);
      db.one("select id from warehouse where id=? for share", wh);
      Recycling.active(db, "warehouse", wh);
    }
    if (id == null || (a.password() != null && !a.password().isEmpty())) check(
      a.password() != null &&
        a.password().length() >= 8 &&
        a.password().getBytes(java.nio.charset.StandardCharsets.UTF_8).length <= 72,
      "密码至少 8 位且不超过 72 字节"
    );
    if (id == null) id = db.insert(
      "insert into sys_user(username,name,enabled,password) values(?,?,?,?)",
      a.username(),
      a.name(),
      a.enabled(),
      Auth.PASSWORD.encode(a.password())
    );
    else {
      check(
        db.run(
          "update sys_user set name=?,enabled=? where id=? and username=?",
          a.name(),
          a.enabled(),
          id,
          a.username()
        ) == 1,
        "账号不存在或登录名已变更"
      );
      if (a.password() != null && !a.password().isEmpty()) db.run(
        "update sys_user set password=? where id=?",
        Auth.PASSWORD.encode(a.password()),
        id
      );
    }
    db.run("delete from sys_user_role where user_id=?", id);
    db.run("insert into sys_user_role(user_id,role_id) values(?,?)", id, a.role_id());
    db.run("delete from sys_user_warehouse where user_id=?", id);
    for (long wh : a.warehouses())
      db.run("insert into sys_user_warehouse(user_id,warehouse_id) values(?,?)", id, wh);
    cache.invalidate("user-" + id);
    return id;
  }

  @Transactional
  public void grants(long id, Grants g) {
    me().need("system");
    db.one("select id from sys_role where id=? and enabled=1 for update", id);
    var set = g.permissions();
    for (long p : set) db.one("select id from sys_permission where enabled=1 and id=? for share", p);
    check(
      (id == 2 || id == 3) &&
        set.contains(7L) &&
        !set.contains(1L) &&
        (id != 3 || Set.of(4L, 7L).containsAll(set)),
      "保留基础读取权限，操作员仅可读取与执行"
    );
    check(!set.contains(3L) || (set.contains(4L) && set.contains(2L)), "制单需同时具备资料和执行权限");
    db.run("delete from sys_role_permission where role_id=?", id);
    for (var p : set) db.run("insert into sys_role_permission(role_id,permission_id) values(?,?)", id, p);
    cache.invalidate("acl");
  }
}
