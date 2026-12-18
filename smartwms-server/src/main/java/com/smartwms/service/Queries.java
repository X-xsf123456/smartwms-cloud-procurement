package com.smartwms.service;

import static com.smartwms.security.Actor.me;

import com.smartwms.common.Rule;
import com.smartwms.mapper.Db;
import com.smartwms.shop.AvatarImage;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class Queries {

  private final Db db;
  private final Cache cache;

  private static final String CUSTOMER = """
  select x.id,x.code,coalesce(a.display_name,x.name) name,x.name archive_name,x.kind,x.enabled,
    x.contact,x.phone business_phone,x.address,x.remark,x.created_at,
    greatest(x.updated_at,coalesce(a.updated_at,x.updated_at),coalesce(v.updated_at,x.updated_at)) updated_at,
    a.username,if(a.id is null,x.phone,p.identifier) phone,e.identifier email,v.jpeg
  from customer x
  left join store_account a on a.customer_id=x.id
  left join store_identity p on p.account_id=a.id and p.kind='phone'
  left join store_identity e on e.account_id=a.id and e.kind='email'
  left join store_avatar v on v.account_id=a.id
  where 1=1
  """;

  private void portrait(Map<String, Object> row) {
    var jpeg = (byte[]) row.remove("jpeg");
    row.put("avatar", jpeg == null ? null : AvatarImage.url(jpeg));
  }

  @Transactional(readOnly = true)
  public Object customer(long id) {
    me().need("master");
    var row = db.one(CUSTOMER + " and x.id=?", id);
    portrait(row);
    if (row.get("username") != null) {
      var addresses = db.rows(
        """
        select d.recipient,d.phone,d.address from store_address d
        join store_account a on a.id=d.account_id where a.customer_id=? and d.is_default=1
        order by d.id desc limit 1
        """,
        id
      );
      if (!addresses.isEmpty()) row.put("shipping", addresses.get(0));
    }
    return row;
  }

  public Object customerOptions() {
    me().need("master");
    return db.rows(
      "select x.id,x.enabled,coalesce(a.display_name,x.name) name from customer x left join store_account a on a.customer_id=x.id where not exists(select 1 from record_recycle t where t.kind='customer' and t.record_id=x.id) order by x.id desc"
    );
  }

  public record Filter(
    String q,
    Long warehouse,
    Long product,
    Long partner,
    String status,
    String from,
    String to,
    int page,
    int size,
    boolean deleted
  ) {}

  public Object list(String kind, Filter f) {
    if (f.deleted && !Orders.LINKS.containsKey(kind)) Recycling.require(kind);
    if (kind.equals("warehouse")) {
      me().need("read");
      return cache.cached("data", "wh:" + me().id() + ":" + f, Db.Page.class, 90, () -> query(kind, f));
    }
    return query(kind, f);
  }

  private Db.Page query(String kind, Filter f) {
    String sql,
      search,
      wh = null,
      product = null,
      partner = null,
      state = null,
      date = "x.created_at";
    var args = new ArrayList<Object>();
    if (Orders.LINKS.containsKey(kind)) {
      Orders.require(kind, false);
      if (f.deleted) Orders.require(kind, true);
      wh = "x.warehouse_id";
      state = "x.status";
      String link = Orders.LINKS.get(kind);
      String extra = "",
        join = "";
      if (!link.isEmpty()) {
        partner = "x." + link;
        var table = switch (kind) {
          case "purchase" -> "supplier";
          case "outbound" -> "customer";
          default -> "purchase_order";
        };
        extra = ",b." + (kind.equals("inbound") ? "order_no" : "name") + " partner";
        join = " left join " + table + " b on b.id=" + partner;
      }
      if (kind.equals("outbound")) {
        extra = ",coalesce(buyer.display_name,b.name) partner,s.order_id store_id,s.shipped_at,s.received_at";
        join += " left join store_account buyer on buyer.customer_id=b.id";
        join += " left join store_order s on s.order_id=x.id";
      }
      join += " left join order_recycle t on t.kind=? and t.order_id=x.id";
      args.add(kind);
      if (f.deleted) {
        extra += ",t.deleted_at,deleter.name deleted_by";
        join += " join sys_user deleter on deleter.id=t.deleted_by";
      }
      sql =
        "select x.*,w.name warehouse,u.name creator_name,r.name reviewer_name,e.name executor_name," +
        "(select sum(qty) from " +
        kind +
        "_order_item where order_id=x.id) quantity" +
        extra +
        " from " +
        kind +
        "_order x join warehouse w on w.id=x.warehouse_id join sys_user u on u.id=x.creator" +
        " left join sys_user r on r.id=x.reviewer left join sys_user e on e.id=x.executor" +
        join +
        (f.deleted ? " where t.order_id is not null" : " where t.order_id is null");
      search = "concat_ws(' ',x.order_no,w.name,u.name,x.remark)";
      if (!me().can("order") && !kind.equals("stocktake")) sql += " and x.status in ('APPROVED','COMPLETED')";
    } else if (kind.equals("customer")) {
      me().need("master");
      sql = CUSTOMER;
      search =
        "concat_ws(' ',x.code,x.name,x.contact,x.phone,a.display_name,a.username,p.identifier,e.identifier)";
      state = "x.enabled";
    } else if (Masters.TABLES.containsKey(kind)) {
      me().need(Set.of("warehouse", "product").contains(kind) ? "read" : "master");
      sql =
        "select x.*" +
        (kind.equals("product") ? ",c.name category" : "") +
        " from " +
        Masters.TABLES.get(kind) +
        " x " +
        (kind.equals("product") ? " join product_category c on c.id=x.category_id" : "") +
        " where 1=1";
      if (kind.equals("warehouse")) wh = "x.id";
      if (kind.equals("product") && !me().can("master")) {
        sql +=
          " and (exists(select 1 from inventory i where i.product_id=x.id and " +
          me().scope("i.warehouse_id") +
          ")";
        for (String t : List.of("inbound", "outbound"))
          sql +=
            " or exists(select 1 from " +
            t +
            "_order_item l join " +
            t +
            "_order h on h.id=l.order_id where h.status='APPROVED' and l.product_id=x.id and " +
            me().scope("h.warehouse_id") +
            ")";
        sql += ")";
      }
      search = "concat_ws(' ',x.code,x.name" + (kind.equals("product") ? ",x.barcode" : "") + ")";
      state = "x.enabled";
    } else switch (kind) {
      case "inventory", "transactions", "alerts" -> {
        boolean alert = kind.equals("alerts"),
          tx = kind.equals("transactions");
        me().need(alert ? "stock" : "read");
        var alias = alert ? "i" : "x";
        wh = alias + ".warehouse_id";
        product = alias + ".product_id";
        sql =
          "select x.*,w.name warehouse,p.name product,p.code,p.unit" +
          (alert ? ",i.qty,i.available,i.safety,i.warehouse_id,i.product_id" : tx ? ",u.name operator" : "") +
          " from " +
          (alert
            ? "inventory_alert x join inventory i on i.id=x.inventory_id"
            : tx
              ? "inventory_transaction x join sys_user u on u.id=x.operator_id"
              : "inventory x") +
          " join warehouse w on w.id=" +
          wh +
          " join product p on p.id=" +
          product +
          " where 1=1";
        search = "concat_ws(' ',p.code,p.name,w.name" + (tx ? ",x.order_no,u.name" : "") + ")";
        if (alert) state = "x.status";
        if (tx) state = "x.kind";
      }
      case "users" -> {
        me().need("system");
        sql = """
        select x.id,x.username,x.name,x.enabled,x.created_at,r.name role,r.id role_id,v.jpeg,
        (select group_concat(warehouse_id) from sys_user_warehouse where user_id=x.id) warehouses
        from sys_user x join sys_user_role ur on ur.user_id=x.id join sys_role r on r.id=ur.role_id left join sys_user_avatar v on v.user_id=x.id where 1=1
        """;
        search = "concat_ws(' ',x.username,x.name)";
        state = "x.enabled";
      }
      case "roles", "permissions" -> {
        me().need("system");
        search = "concat_ws(' ',x.name,x.code)";
        sql = kind.equals("roles")
          ? "select x.*,(select group_concat(permission_id) from sys_role_permission where role_id=x.id) permissions from sys_role x where 1=1"
          : "select x.*,(select group_concat(r.name) from sys_role_permission a join sys_role r on r.id=a.role_id where a.permission_id=x.id) roles from sys_permission x where 1=1";
      }
      case "logs", "logins" -> {
        sql = "select x.* from sys_" + (kind.equals("logs") ? "operation" : "login") + "_log x where 1=1";
        if (!me().admin()) {
          sql += " and x.username=?";
          args.add(me().username());
        }
        search = "concat_ws(' ',x.username,x.module,x.action,x.reference_no)";
        state = "x.success";
      }
      default -> throw new Rule(404, "模块不存在");
    }
    if (!Orders.LINKS.containsKey(kind) && !f.deleted) {
      sql += " and not exists(select 1 from record_recycle t where t.kind=? and t.record_id=x.id)";
      args.add(kind);
    }
    if (wh != null) {
      sql += " and " + me().scope(wh);
      if (f.warehouse != null) {
        me().warehouse(f.warehouse);
        sql += " and " + wh + "=?";
        args.add(f.warehouse);
      }
    }
    if (f.product != null && product != null) {
      sql += " and " + product + "=?";
      args.add(f.product);
    }
    if (f.partner != null && partner != null) {
      sql += " and " + partner + "=?";
      args.add(f.partner);
    }
    if (f.q != null && !f.q.isBlank()) {
      sql += " and " + search + " like ?";
      args.add("%" + f.q.strip() + "%");
    }
    boolean filterOriginal = f.deleted && "x.enabled".equals(state) && f.status != null && !f.status.isBlank();
    if (!filterOriginal && f.status != null && !f.status.isBlank() && state != null) {
      sql += " and " + state + "=?";
      args.add(f.status);
    }
    if (f.from != null && !f.from.isBlank()) {
      sql += " and " + date + ">=?";
      args.add(java.time.LocalDate.parse(f.from));
    }
    if (f.to != null && !f.to.isBlank()) {
      sql += " and " + date + "<?";
      args.add(java.time.LocalDate.parse(f.to).plusDays(1));
    }
    if (f.deleted && !Orders.LINKS.containsKey(kind)) {
      sql =
        "select z.*,t.deleted_at,u.name deleted_by,t.was_enabled from (" +
        sql +
        ") z join record_recycle t on t.record_id=z.id and t.kind=? join sys_user u on u.id=t.deleted_by";
      args.add(kind);
      if (filterOriginal) {
        sql += " where t.was_enabled=?";
        args.add(f.status);
      }
    }
    var page = db.page(sql, args, f.page, f.size, f.deleted);
    if (f.deleted) for (var row : page.rows()) {
      var enabled = row.remove("was_enabled");
      if (enabled != null) row.put("enabled", enabled);
    }
    if (kind.equals("customer") || kind.equals("users")) page.rows().forEach(this::portrait);
    return page;
  }
}
