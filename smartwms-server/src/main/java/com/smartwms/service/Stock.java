package com.smartwms.service;

import static com.smartwms.common.Rule.*;
import static com.smartwms.security.Actor.me;

import com.smartwms.entity.Inventory;
import com.smartwms.mapper.*;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class Stock {

  private final InventoryMapper mapper;
  private final Db db;
  private final Cache cache;

  Inventory lock(long wh, long pid) {
    db.run("insert into inventory(warehouse_id,product_id) values(?,?) on duplicate key update id=id", wh, pid);
    var row = mapper.lock(wh, pid);
    Recycling.active(db, "inventory", row.getId());
    return row;
  }

  void change(Inventory row, long delta, long freeze, String kind, String no) {
    changeAs(row, delta, freeze, kind, no, me().id());
  }

  void changeAs(Inventory row, long delta, long freeze, String kind, String no, long operator) {
    check(
      mapper.change(row.getId(), row.getVersion(), delta, freeze) == 1,
      "可用库存或锁定量不足，或库存已变更"
    );
    db.run(
      """
      insert into inventory_transaction(warehouse_id,product_id,order_no,kind,before_qty,delta,after_qty,locked_delta,operator_id)
      values(?,?,?,?,?,?,?,?,?)
      """,
      row.getWarehouseId(),
      row.getProductId(),
      no,
      kind,
      row.getQty(),
      delta,
      row.getQty() + delta,
      freeze,
      operator
    );
    evaluate(row.getId());
  }

  @Transactional
  public String adjust(long id, String action, long qty) {
    me().need("stock");
    var found = mapper.selectById(id);
    check(found != null, "库存不存在");
    me().warehouse(found.getWarehouseId());
    var row = mapper.lock(found.getWarehouseId(), found.getProductId());
    check(row != null && row.getId() == id, "库存记录已变更");
    Recycling.active(db, "inventory", id);
    if (action.equals("safety")) {
      db.run("update inventory set safety=? where id=?", qty, id);
      evaluate(id);
      return "" + id;
    }
    check((action.equals("lock") || action.equals("unlock")) && qty > 0, "锁定或解锁数量应大于零");
    if (action.equals("unlock")) {
      long reserved = db
        .rows("select qty from store_hold where inventory_id=? for update", id)
        .stream()
        .mapToLong(h -> Db.n(h, "qty"))
        .sum();
      check(row.getLocked() - reserved >= qty, "手动锁定量不足，客户订单的预留库存不可解锁");
    }
    String no = Orders.serial(action);
    change(row, 0, action.equals("lock") ? qty : -qty, action, no);
    return no;
  }

  private void evaluate(long id) {
    var inv = mapper.selectById(id);
    var alerts = db.rows("select id,status from inventory_alert where inventory_id=? for update", id);
    boolean low = inv.getQty() - inv.getLocked() < inv.getSafety();
    long alertId;
    if (alerts.isEmpty()) {
      if (!low) return;
      alertId = db.insert(
        "insert into inventory_alert(inventory_id,status,opened_at) values(?,'OPEN',now())",
        id
      );
    } else {
      var a = alerts.get(0);
      if (low != a.get("status").equals("RESOLVED")) return;
      alertId = Db.n(a, "id");
      // A new low-stock event must surface even if an earlier incident was recycled.
      if (low) db.run("delete from record_recycle where kind='alerts' and record_id=?", alertId);
      db.run(
        "update inventory_alert set status=?,opened_at=if(?,now(),opened_at) where id=?",
        low ? "OPEN" : "RESOLVED",
        low,
        alertId
      );
    }
    record(alertId, null, low ? "可用数量低于安全库存" : "可用库存已恢复");
    cache.invalidate("data");
  }

  private void record(long alertId, Long user, String note) {
    db.run("insert into inventory_alert_record(alert_id,operator_id,note) values(?,?,?)", alertId, user, note);
  }

  @Scheduled(fixedDelay = 300000, initialDelay = 60000)
  @Transactional
  public void scan() {
    var rows = db.rows(
      """
      select i.id from inventory i left join inventory_alert a on a.inventory_id=i.id
      where not exists(select 1 from record_recycle t where t.kind='inventory' and t.record_id=i.id)
         and ((i.available<i.safety and (a.id is null or a.status='RESOLVED'))
         or (i.available>=i.safety and a.status<>'RESOLVED')) order by i.warehouse_id,i.product_id for update
      """
    );
    rows.forEach(row -> evaluate(Db.n(row, "id")));
  }

  @Transactional
  public void handle(long id, String note) {
    me().need("stock");
    check(
      db.run(
        "update inventory_alert a join inventory i on i.id=a.inventory_id set a.status='HANDLED' where a.id=? and a.status='OPEN' and " +
          me().scope("i.warehouse_id"),
        id
      ) == 1,
      "预警不存在或已处理"
    );
    Recycling.active(db, "alerts", id);
    record(id, me().id(), note);
  }

  public Object history(long id) {
    me().need("stock");
    return db.rows(
      "select r.*,u.name operator from inventory_alert_record r join inventory_alert a on a.id=r.alert_id " +
        "join inventory i on i.id=a.inventory_id left join sys_user u on u.id=r.operator_id where a.id=? and " +
        me().scope("i.warehouse_id") +
        " order by r.id desc",
      id
    );
  }
}
