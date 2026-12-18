package com.smartwms.service;

import static com.smartwms.common.Rule.*;
import static com.smartwms.security.Actor.me;

import com.smartwms.common.Rule;
import com.smartwms.dto.Forms.Selection;
import com.smartwms.mapper.Db;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The type whitelist is also the only source of SQL identifiers for deletion. */
@Service
@RequiredArgsConstructor
public class Recycling {

  private final Db db;
  private final Cache cache;

  private static final Map<String, String> TABLES = Map.of(
    "inventory",
    "inventory",
    "transactions",
    "inventory_transaction",
    "alerts",
    "inventory_alert",
    "users",
    "sys_user",
    "roles",
    "sys_role",
    "permissions",
    "sys_permission",
    "logs",
    "sys_operation_log",
    "logins",
    "sys_login_log"
  );

  private static boolean switchesEnabled(String kind) {
    return Masters.TABLES.containsKey(kind) || Set.of("users", "roles", "permissions").contains(kind);
  }

  static void require(String kind) {
    switch (kind) {
      case "warehouse", "users", "roles", "permissions" -> me().need("system");
      case "logs", "logins" -> allow(me().admin());
      case "inventory", "transactions", "alerts" -> me().need("stock");
      default -> {
        check(Masters.TABLES.containsKey(kind), "未知回收站");
        me().need("master");
      }
    }
  }

  // Call after acquiring the source row lock for every write from a potentially stale page.
  static void active(Db db, String kind, long id) {
    if (
      !db
        .rows("select record_id from record_recycle where kind=? and record_id=? for update", kind, id)
        .isEmpty()
    ) throw new Rule(
      409,
      kind.equals("inventory") ? "库存已移入回收站，请先恢复该库存记录" : "记录已移入回收站，请先恢复"
    );
  }

  private Map<String, Object> lock(String kind, String table, long id) {
    String where = switch (kind) {
      case "warehouse" -> me().scope("x.id");
      case "inventory", "transactions" -> me().scope("x.warehouse_id");
      case "alerts" -> "exists(select 1 from inventory i where i.id=x.inventory_id and " +
        me().scope("i.warehouse_id") +
        ")";
      default -> "1=1";
    };
    String fields = kind.equals("users") ? "x.id,x.username,x.enabled" : "x.*";
    return db.one("select " + fields + " from " + table + " x where x.id=? and " + where + " for update", id);
  }

  private void protect(String kind, long id, Map<String, Object> row) {
    switch (kind) {
      case "users" -> {
        check(id != me().id() && !"@store".equals(row.get("username")), "不能删除当前用户或系统服务账号");
        check(
          db.rows("select id from sys_user_role where user_id=? and role_id=1 for update", id).isEmpty(),
          "不能删除超级管理员"
        );
      }
      case "roles" -> check(!"SUPER_ADMIN".equals(row.get("code")), "不能删除超级管理员角色");
      case "permissions" -> check(
        !Set.of("system", "read").contains(row.get("code")),
        "系统管理和基础读取权限不可删除"
      );
      case "inventory" -> check(Db.n(row, "locked") == 0, "库存存在锁定量或客户预留，请先完成相关业务");
      case "product", "warehouse" -> {
        String column = kind.equals("product") ? "product_id" : "warehouse_id";
        check(
          db
            .rows(
              "select h.order_id from store_hold h join inventory i on i.id=h.inventory_id where i." +
                column +
                "=? limit 1 for update",
              id
            )
            .isEmpty(),
          "存在商城预留库存，请先处理相关订单"
        );
      }
      case "customer" -> check(
        db
          .rows(
            "select o.id from outbound_order o join store_order s on s.order_id=o.id where o.customer_id=? and (o.status in ('PENDING','APPROVED') or (o.status='COMPLETED' and s.received_at is null)) limit 1 for update",
            id
          )
          .isEmpty(),
        "客户有未完成的商城订单"
      );
    }
  }

  @Transactional
  public List<Long> apply(String kind, Selection selection, String action) {
    require(kind);
    check(Set.of("delete", "restore", "purge").contains(action), "操作无效");
    var ids = selection.sortedIds();
    var table = Masters.TABLES.getOrDefault(kind, TABLES.get(kind));
    for (long id : ids) {
      var row = lock(kind, table, id);
      var markers = db.rows(
        "select was_enabled from record_recycle where kind=? and record_id=? for update",
        kind,
        id
      );
      if (action.equals("delete")) {
        if (!markers.isEmpty()) throw new Rule(409, "记录已移入回收站，请刷新");
        protect(kind, id, row);
        db.run(
          "insert into record_recycle(kind,record_id,deleted_by,was_enabled) values(?,?,?,?)",
          kind,
          id,
          me().id(),
          row.get("enabled")
        );
        if (switchesEnabled(kind)) db.run("update " + table + " set enabled=0 where id=?", id);
        if (kind.equals("customer")) db.run(
          """
          insert into store_password_epoch(account_id,revision)
          select id,1 from store_account where customer_id=?
          on duplicate key update revision=revision+1
          """,
          id
        );
      } else {
        if (markers.isEmpty()) throw new Rule(409, "记录不在回收站中，请刷新");
        if (action.equals("purge")) {
          protect(kind, id, row);
          try {
            purge(kind, table, id, row);
          } catch (DataIntegrityViolationException e) {
            throw new Rule(400, "记录 #" + id + " 仍被其他数据引用，请先处理关联记录。本次操作已撤销");
          }
        } else if (switchesEnabled(kind)) {
          db.run("update " + table + " set enabled=? where id=?", markers.get(0).get("was_enabled"), id);
        }
        db.run("delete from record_recycle where kind=? and record_id=?", kind, id);
      }
      if (kind.equals("users")) cache.invalidate("user-" + id);
      if (kind.equals("roles")) {
        for (var user : db.rows("select user_id from sys_user_role where role_id=?", id))
          cache.invalidate("user-" + user.get("user_id"));
      }
    }
    if (Set.of("permissions", "roles", "warehouse").contains(kind)) cache.invalidate("identities");
    return ids;
  }

  private void purge(String kind, String table, long id, Map<String, Object> row) {
    switch (kind) {
      case "inventory" -> {
        check(Db.n(row, "qty") == 0, "只有库存量和锁定量均为零时才能彻底删除，请先恢复并完成库存业务");
        check(
          db.rows("select id from inventory_alert where inventory_id=? for update", id).isEmpty(),
          "请先处理并彻底删除关联的预警记录"
        );
        check(
          db
            .rows(
              "select o.id from stocktake_order o join stocktake_order_item l on l.order_id=o.id where o.warehouse_id=? and l.product_id=? and o.status in ('DRAFT','PENDING','APPROVED') limit 1 for update",
              row.get("warehouse_id"),
              row.get("product_id")
            )
            .isEmpty(),
          "库存仍有关联盘点单"
        );
      }
      case "transactions" -> db.run(
        """
        insert into inventory_daily_removed(warehouse_id,product_id,day_key,kind,delta,locked_delta)
        values(?,?,date(?),?,?,?) as entry
        on duplicate key update delta=inventory_daily_removed.delta+entry.delta,locked_delta=inventory_daily_removed.locked_delta+entry.locked_delta
        """,
        row.get("warehouse_id"),
        row.get("product_id"),
        row.get("created_at"),
        row.get("kind"),
        row.get("delta"),
        row.get("locked_delta")
      );
      case "alerts" -> db.run("delete from inventory_alert_record where alert_id=?", id);
      case "users" -> {
        db.run("delete from sys_user_warehouse where user_id=?", id);
        db.run("delete from sys_user_role where user_id=?", id);
      }
      case "roles" -> {
        check(
          db.rows("select user_id from sys_user_role where role_id=? limit 1 for update", id).isEmpty(),
          "请先为关联用户更换角色"
        );
        db.run("delete from sys_role_permission where role_id=?", id);
      }
      case "permissions" -> db.run("delete from sys_role_permission where permission_id=?", id);
    }
    check(db.run("delete from " + table + " where id=?", id) == 1, "记录不存在");
  }
}
