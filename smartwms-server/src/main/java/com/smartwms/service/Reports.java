package com.smartwms.service;

import static com.smartwms.security.Actor.me;

import com.smartwms.mapper.Db;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class Reports {

  private final Db db;
  private final Cache cache;

  public Object report(Long warehouse) {
    me().need("stats");
    if (warehouse != null) me().warehouse(warehouse);
    String key =
      me().id() + ":" + warehouse + ":" + java.time.LocalDate.now(java.time.ZoneId.of("Asia/Shanghai"));
    return cache.cached("data", "report:" + key, Map.class, 30, () -> build(warehouse, key));
  }

  private Map<String, Object> build(Long warehouse, String key) {
    String scope = me().scope("i.warehouse_id") + (warehouse == null ? "" : " and i.warehouse_id=" + warehouse);
    var result = new HashMap<String, Object>();
    for (String t : List.of("product", "supplier", "customer"))
      result.put(
        t,
        db.num(
          "select count(*) from " +
            t +
            " x where not exists(select 1 from record_recycle r where r.kind=? and r.record_id=x.id)",
          t
        )
      );
    result.put(
      "warehouse",
      db.num(
        "select count(*) from warehouse w where not exists(select 1 from record_recycle r where r.kind='warehouse' and r.record_id=w.id) and " +
          me().scope("id") +
          (warehouse == null ? "" : " and id=" + warehouse)
      )
    );
    result.put("qty", db.num("select coalesce(sum(qty),0) from inventory i where " + scope));
    result.put(
      "alerts",
      cache.cached("data", "alerts:" + key, Long.class, 30, () ->
        db.num(
          "select count(*) from inventory_alert a join inventory i on i.id=a.inventory_id where a.status='OPEN' and not exists(select 1 from record_recycle r where r.kind='alerts' and r.record_id=a.id) and " +
            scope
        )
      )
    );
    String movement = """
    (select warehouse_id,kind,delta,created_at from inventory_transaction where created_at>=curdate()-interval 6 day
    union all select warehouse_id,kind,delta,day_key from inventory_daily_removed where day_key>=curdate()-interval 6 day) i
    """;
    result.put(
      "today",
      db.one(
        "select coalesce(sum(if(kind='inbound',delta,0)),0) incoming,coalesce(sum(if(kind='outbound',-delta,0)),0) outgoing from " +
          movement +
          " where created_at>=curdate() and " +
          scope
      )
    );
    result.put(
      "trend",
      db.rows(
        """
        select date_format(created_at,'%%Y-%%m-%%d') day_key,sum(if(kind='inbound',delta,0)) incoming,
        sum(if(kind='outbound',-delta,0)) outgoing from %s where
        """.formatted(movement) +
          scope +
          " group by day_key order by day_key"
      )
    );
    result.put("todayDate", db.one("select date_format(curdate(),'%Y-%m-%d') d").get("d"));
    result.put(
      "top",
      db.rows(
        "select p.name,sum(qty) value from inventory i join product p on p.id=i.product_id where " +
          scope +
          " group by p.id order by value desc limit 10"
      )
    );
    result.put(
      "distribution",
      db.rows(
        "select w.name,sum(qty) value from inventory i join warehouse w on w.id=i.warehouse_id where " +
          scope +
          " group by w.id order by value desc"
      )
    );
    result.put(
      "categories",
      db.rows(
        "select c.name,count(*) value from product p join product_category c on p.category_id=c.id where not exists(select 1 from record_recycle r where (r.kind='category' and r.record_id=c.id) or (r.kind='product' and r.record_id=p.id)) group by c.id"
      )
    );
    for (String kind : List.of("purchase", "outbound")) {
      result.put(
        kind,
        db.rows(
          "select date_format(completed_at,'%Y-%m') month_key,sum(total) amount from (select completed_at,warehouse_id,total from " +
            kind +
            "_order where status='COMPLETED' union all select completed_at,warehouse_id,total from order_history where kind=? and status='COMPLETED') i where " +
            scope +
            " group by month_key order by month_key desc limit 12",
          kind
        )
      );
    }
    return result;
  }
}
