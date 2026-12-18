package com.smartwms.service;

import static com.smartwms.common.Rule.check;
import static com.smartwms.mapper.Db.n;

import com.smartwms.common.Rule;
import com.smartwms.mapper.Db;
import com.smartwms.security.Actor;
import com.smartwms.shop.StoreAccounts.Buyer;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class StoreOrders {

  private final Db db;
  private final Stock stock;
  private final Cache cache;

  @org.springframework.beans.factory.annotation.Value("${wms.hold-hours:24}")
  private int holdHours;

  public int holdHours() {
    return Math.max(1, holdHours);
  }

  public List<Long> due() {
    return db
      .rows(
        """
        select o.id from store_order s join outbound_order o on o.id=s.order_id
        where o.status='PENDING' and s.created_at <= timestampadd(hour,-?,now())
        order by o.id limit 100
        """,
        holdHours()
      )
      .stream()
      .map(row -> n(row, "id"))
      .toList();
  }

  @Transactional
  public void expire(long id) {
    var rows = db.rows(
      """
      select o.order_no from outbound_order o join store_order s on o.id=s.order_id
      where o.id=? and o.status='PENDING' and s.created_at <= timestampadd(hour,-?,now()) for update
      """,
      id,
      holdHours()
    );
    if (rows.isEmpty()) return;
    release(id, rows.get(0).get("order_no").toString(), serviceUser());
    db.run("update outbound_order set status='CANCELLED' where id=?", id);
    event(id, "待审核超时，订单已取消，预留库存已释放");
    cache.invalidate("data");
  }

  public record Choice(@Positive long productId, @Min(0) @Max(9999) Integer qty, Boolean favorite) {}

  public record Item(
    @Positive long productId,
    @Min(1) @Max(9999) int qty,
    @NotNull @PositiveOrZero BigDecimal price
  ) {}

  public record Destination(
    @NotBlank @Size(max = 60) String recipient,
    @NotBlank @Size(max = 24) String phone,
    @NotBlank @Size(max = 200) String address
  ) {
    static Destination from(Map<String, Object> row) {
      return new Destination(
        (String) row.get("recipient"),
        (String) row.get("phone"),
        (String) row.get("address")
      );
    }
  }

  public record Checkout(
    @Positive long addressId,
    @Valid Destination destination,
    @NotBlank @Pattern(regexp = "[A-Za-z0-9_-]{12,64}") String requestId,
    @Size(max = 240) String note,
    @NotEmpty @Size(max = 100) List<@NotNull @Valid Item> items
  ) {}

  public record Shipment(
    @NotBlank @Size(max = 50) String carrier,
    @NotBlank @Pattern(regexp = "[A-Za-z0-9-]{4,64}") String trackingNo
  ) {}

  public List<Map<String, Object>> catalog() {
    return catalog(List.of());
  }

  public List<Map<String, Object>> catalog(List<Long> ids) {
    String scope = ids.isEmpty()
      ? ""
      : " and p.id in (" + String.join(",", Collections.nCopies(ids.size(), "?")) + ")";
    return db.rows(
      """
      select p.id,p.name,p.code,p.spec,p.unit,p.price,p.image,c.name category,
        coalesce(max(if(w.enabled=1,i.available,0)),0) available
      from product p join product_category c on p.category_id=c.id
      left join inventory i on i.product_id=p.id and not exists(select 1 from record_recycle t where t.kind='inventory' and t.record_id=i.id) left join warehouse w on w.id=i.warehouse_id
      where p.enabled=1 and c.enabled=1
      """ +
        scope +
        " group by p.id,c.name order by p.id",
      ids.toArray()
    );
  }

  public Object selections(long id) {
    return db.rows(
      """
      select s.product_id,s.qty,s.favorite,p.name,p.code,p.unit,p.price,p.image
      from store_selection s join product p on p.id=s.product_id
      where s.account_id=? and (s.qty>0 or s.favorite=1) order by s.updated_at desc
      """,
      id
    );
  }

  @Transactional
  public void select(long id, Choice form) {
    check(form.qty != null || form.favorite != null, "未指定操作");
    db.one("select id from store_account where id=? for update", id);
    if (Boolean.TRUE.equals(form.favorite) || (form.qty != null && form.qty > 0)) check(
      db.num(
        "select count(*) from product p join product_category c on p.category_id=c.id where p.id=? and p.enabled and c.enabled",
        form.productId
      ) > 0,
      "商品已下架"
    );
    db.run(
      """
      insert into store_selection(account_id,product_id,qty,favorite) values(?,?,coalesce(?,0),coalesce(?,0))
      on duplicate key update qty=coalesce(?,qty),favorite=coalesce(?,favorite)
      """,
      id,
      form.productId,
      form.qty,
      form.favorite,
      form.qty,
      form.favorite
    );
    db.run(
      "delete from store_selection where account_id=? and product_id=? and qty=0 and favorite=0",
      id,
      form.productId
    );
  }

  private long serviceUser() {
    return db.num("select id from sys_user where username='@store' and enabled=0");
  }

  private long warehouse(List<Item> items) {
    Set<Long> choices = null;
    for (Item item : items) {
      Set<Long> eligible = new TreeSet<>();
      for (var r : db.rows(
        "select warehouse_id from inventory i join warehouse w on i.warehouse_id=w.id where w.enabled=1 and i.product_id=? and i.available>=? and not exists(select 1 from record_recycle t where t.kind='inventory' and t.record_id=i.id)",
        item.productId,
        item.qty
      ))
        eligible.add(n(r, "warehouse_id"));
      if (choices == null) choices = eligible;
      else choices.retainAll(eligible);
      check(!choices.isEmpty(), "没有单个仓库能配齐整单，请减少数量或分开下单");
    }
    long wh = choices.iterator().next();
    db.one("select id from warehouse where enabled=1 and id=? for share", wh);
    return wh;
  }

  private String repeatedOrder(Map<String, Object> order, Checkout form, List<Item> lines, long uid) {
    var destination = form.destination();
    if (destination == null) {
      var rows = db.rows(
        "select recipient,phone,address from store_address where account_id=? and id=?",
        uid,
        form.addressId()
      );
      if (!rows.isEmpty()) destination = Destination.from(rows.get(0));
    }
    var saved = db.rows(
      "select product_id,qty,price from outbound_order_item where order_id=? order by product_id",
      order.get("id")
    );
    boolean same =
      Destination.from(order).equals(destination) &&
      Objects.equals(order.get("remark"), form.note()) &&
      saved.size() == lines.size();
    for (int i = 0; same && i < saved.size(); i++) {
      var line = lines.get(i);
      var item = saved.get(i);
      same =
        n(item, "product_id") == line.productId() &&
        n(item, "qty") == line.qty() &&
        ((BigDecimal) item.get("price")).compareTo(line.price()) == 0;
    }
    if (!same) throw new Rule(409, "该请求已生成其他订单，请先核对我的订单再提交");
    return (String) order.get("order_no");
  }

  @Transactional
  public String checkout(Buyer buyer, Checkout form) {
    long uid = buyer.id();
    db.one("select id from customer where id=? and enabled=1 for share", buyer.customerId());
    db.one("select id from store_account where id=? for update", uid);
    var lines = form.items.stream().sorted(Comparator.comparingLong(Item::productId)).toList();
    check(lines.stream().map(Item::productId).distinct().count() == lines.size(), "商品重复");
    var previous = db.rows(
      "select o.id,o.order_no,o.remark,s.recipient,s.phone,s.address from store_order s join outbound_order o on o.id=s.order_id where s.account_id=? and s.request_id=?",
      uid,
      form.requestId
    );
    if (!previous.isEmpty()) return repeatedOrder(previous.get(0), form, lines, uid);
    var addresses = db.rows("select * from store_address where account_id=? and id=?", uid, form.addressId);
    if (addresses.isEmpty()) throw new Rule(404, "收货地址不存在，请重新选择");
    var address = addresses.get(0);
    if (form.destination() != null && !form.destination().equals(Destination.from(address))) throw new Rule(
      409,
      "收货地址已变化，请核对后重新提交"
    );
    long wh = warehouse(lines);
    long operator = serviceUser();
    String no = Orders.serial("web");
    long id = db.insert(
      """
      insert into outbound_order(order_no,warehouse_id,customer_id,status,total,creator,remark)
      values(?,?,?,'PENDING',0,?,?)
      """,
      no,
      wh,
      buyer.customerId(),
      operator,
      form.note
    );
    db.run(
      "insert into store_order(order_id,account_id,request_id,recipient,phone,address) values(?,?,?,?,?,?)",
      id,
      uid,
      form.requestId,
      address.get("recipient"),
      address.get("phone"),
      address.get("address")
    );
    BigDecimal total = BigDecimal.ZERO;
    for (Item item : lines) {
      long pid = item.productId;
      var product = db.one(
        "select price from product p join product_category c on c.id=p.category_id where p.enabled=1 and c.enabled=1 and p.id=? for share",
        pid
      );
      BigDecimal price = (BigDecimal) product.get("price");
      check(price.compareTo(item.price) == 0, "商品价格已变更，请刷新确认后再提交");
      check(
        db.run(
          "update store_selection set qty=0 where account_id=? and product_id=? and qty=?",
          uid,
          pid,
          item.qty
        ) == 1,
        "购物车已变化，请刷新后重试"
      );
      db.run("delete from store_selection where account_id=? and product_id=? and favorite=0", uid, pid);
      var inv = stock.lock(wh, pid);
      stock.changeAs(inv, 0, item.qty, "lock", "H-" + no, operator);
      db.run("insert into store_hold(inventory_id,order_id,qty) values(?,?,?)", inv.getId(), id, item.qty);
      db.run(
        "insert into outbound_order_item(order_id,product_id,qty,price) values(?,?,?,?)",
        id,
        pid,
        item.qty,
        price
      );
      total = total.add(price.multiply(BigDecimal.valueOf(item.qty)));
    }
    db.run("update outbound_order set total=? where id=?", total, id);
    event(id, "订单已提交，库存已预留");
    cache.invalidate("data");
    return no;
  }

  private void event(long id, String message) {
    db.run("insert into store_event(order_id,message) values(?,?)", id, message);
  }

  private boolean online(long id) {
    return db.num("select count(*) from store_order where order_id=?", id) > 0;
  }

  // The caller holds the outbound header lock. Release only the units held by this order.
  private void release(long id, String no, long operator) {
    var rows = db.rows(
      """
      select i.warehouse_id,i.product_id,h.qty from store_hold h join inventory i on i.id=h.inventory_id
      where h.order_id=? order by i.product_id
      """,
      id
    );
    for (var r : rows) {
      var inv = stock.lock(n(r, "warehouse_id"), n(r, "product_id"));
      long qty = n(r, "qty");
      consume(id, inv.getId(), qty);
      stock.changeAs(inv, 0, -qty, "unlock", "R-" + no, operator);
    }
  }

  long consume(long id, long inventoryId, long qty) {
    if (!online(id)) return 0;
    check(
      db.run("delete from store_hold where inventory_id=? and order_id=? and qty=?", inventoryId, id, qty) == 1,
      "预留记录不一致"
    );
    return -qty;
  }

  void onAction(long id, String no, String action) {
    if (!online(id)) return;
    switch (action) {
      case "approve" -> {
        check(
          db.num(
            "select count(*) from store_order where order_id=? and created_at>timestampadd(hour,-?,now())",
            id,
            holdHours()
          ) == 1,
          "订单预留已超时，请刷新列表"
        );
        event(id, "审核通过，仓库备货中");
      }
      case "confirm" -> event(id, "仓库已出库，等待交运");
      case "reject", "cancel" -> {
        release(id, no, Actor.me().id());
        event(id, action.equals("reject") ? "审核未通过，已释放预留库存" : "仓库已取消订单");
      }
      default -> throw new Rule(400, "不支持该操作");
    }
  }

  void attachDetails(long id, Map<String, Object> order) {
    var rows = db.rows(
      "select recipient,phone,address,carrier,tracking_no,shipped_at,received_at from store_order where order_id=?",
      id
    );
    if (!rows.isEmpty()) order.putAll(rows.get(0));
  }

  @Transactional
  public String ship(long id, Shipment form) {
    var user = Actor.me();
    user.need("execute");
    var h = db.one(
      "select order_no,status from outbound_order where id=? and " + user.scope("warehouse_id") + " for update",
      id
    );
    check("COMPLETED".equals(h.get("status")), "只能登记已出库订单");
    check(
      db.run(
        "update store_order set carrier=?,tracking_no=?,shipped_at=now() where order_id=? and shipped_at is null",
        form.carrier.strip(),
        form.trackingNo,
        id
      ) == 1,
      "该订单不可重复发货"
    );
    event(id, "已交运 · " + form.carrier.strip());
    return h.get("order_no").toString();
  }

  @Transactional
  public void cancel(long uid, long id) {
    var h = db.one(
      "select o.status,o.order_no from outbound_order o join store_order s on s.order_id=o.id where o.id=? and s.account_id=? for update",
      id,
      uid
    );
    check("PENDING".equals(h.get("status")), "仅待审核的订单可以自行取消");
    release(id, h.get("order_no").toString(), serviceUser());
    db.run("update outbound_order set status='CANCELLED' where id=?", id);
    event(id, "您已取消订单，预留库存已释放");
    cache.invalidate("data");
  }

  @Transactional
  public void receive(long uid, long id) {
    check(
      db.run(
        "update store_order set received_at=now() where account_id=? and order_id=? and shipped_at is not null and received_at is null",
        uid,
        id
      ) == 1,
      "订单尚未发货或已签收"
    );
    event(id, "已确认收货");
  }

  public Object orders(long uid) {
    var orders = db.rows(
      """
      select o.id,o.order_no,o.status,o.remark,o.total,o.created_at,o.reviewed_at,o.completed_at,w.name warehouse,
      timestampadd(hour,?,s.created_at) expires_at,s.recipient,s.phone,s.address,s.carrier,s.tracking_no,s.shipped_at,s.received_at
      from store_order s join outbound_order o on o.id=s.order_id join warehouse w on w.id=o.warehouse_id
      where s.account_id=? order by o.id desc
      """,
      holdHours(),
      uid
    );
    var items = db
      .rows(
        """
        select l.order_id,l.qty,l.price,l.product_id,p.code,p.name,p.unit,p.image
        from outbound_order_item l join product p on p.id=l.product_id join store_order s on s.order_id=l.order_id
        where s.account_id=? order by l.product_id
        """,
        uid
      )
      .stream()
      .collect(java.util.stream.Collectors.groupingBy(r -> n(r, "order_id")));
    for (var o : orders) o.put("items", items.get(n(o, "id")));
    return orders;
  }

  public Object messages(long uid) {
    return db.rows(
      """
      select e.id,e.order_id,o.order_no,e.message,e.seen,e.created_at
      from store_event e join store_order s on s.order_id=e.order_id join outbound_order o on o.id=s.order_id
      where s.account_id=? order by e.id desc
      """,
      uid
    );
  }

  public void read(long uid) {
    db.run(
      "update store_event e join store_order s on s.order_id=e.order_id set e.seen=1 where s.account_id=?",
      uid
    );
  }
}
