package com.smartwms.service;

import static com.smartwms.common.Rule.*;
import static com.smartwms.mapper.Db.n;
import static com.smartwms.security.Actor.me;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartwms.common.Rule;
import com.smartwms.dto.Forms.*;
import com.smartwms.mapper.Db;
import java.math.BigDecimal;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class Orders {

  private final Db db;
  private final ObjectMapper json;
  private final Stock stock;
  private final StoreOrders store;
  static final Map<String, String> LINKS = Map.of(
    "purchase",
    "supplier_id",
    "inbound",
    "purchase_id",
    "outbound",
    "customer_id",
    "stocktake",
    ""
  );

  static void require(String kind, boolean edit) {
    check(LINKS.containsKey(kind), "单据类型错误");
    me().need(kind.equals("stocktake") ? "stock" : edit || kind.equals("purchase") ? "order" : "execute");
  }

  public static String serial(String type) {
    return (
      type.substring(0, 2).toUpperCase(Locale.ROOT) +
      "-" +
      UUID.randomUUID().toString().replace("-", "").substring(0, 16).toUpperCase(Locale.ROOT)
    );
  }

  private Map<String, Object> header(String kind, long id, boolean lock) {
    return db.one(
      "select * from " +
        kind +
        "_order where id=? and " +
        me().scope("warehouse_id") +
        (lock ? " for update" : ""),
      id
    );
  }

  // Always lock the scoped order first, including when guarding writes from stale pages.
  private void requireActive(String kind, long id) {
    if (
      !db.rows("select order_id from order_recycle where kind=? and order_id=? for update", kind, id).isEmpty()
    ) throw new Rule(409, "单据已移入回收站，请先恢复");
  }

  @Transactional
  public List<String> recycle(String kind, Selection selection, String action) {
    require(kind, false);
    require(kind, true);
    check(Set.of("delete", "restore", "purge").contains(action), "操作无效");
    var numbers = new ArrayList<String>();
    for (long id : selection.sortedIds()) {
      var h = header(kind, id, true);
      var no = h.get("order_no").toString();
      if (!action.equals("delete")) {
        if (db.run("delete from order_recycle where kind=? and order_id=?", kind, id) != 1) throw new Rule(
          409,
          no + " 不在回收站中，请刷新后重试"
        );
        if (action.equals("purge")) purge(kind, id, h);
      } else {
        requireActive(kind, id);
        var status = h.get("status").toString();
        check(
          Set.of("DRAFT", "REJECTED", "CANCELLED", "COMPLETED").contains(status),
          no + " 仍在处理中，请先完成或取消"
        );
        if (kind.equals("outbound") && status.equals("COMPLETED")) {
          check(
            db.num("select count(*) from store_order where order_id=? and received_at is null", id) == 0,
            no + " 尚未签收，暂不能删除"
          );
        }
        db.run("insert into order_recycle(kind,order_id,deleted_by) values(?,?,?)", kind, id, me().id());
      }
      numbers.add(no);
    }
    return numbers;
  }

  // Purge removes operational records. Preserve the historic document and posted amounts.
  private void purge(String kind, long id, Map<String, Object> h) {
    String table = kind + "_order";
    String status = (String) h.get("status");
    check(Set.of("DRAFT", "CANCELLED", "COMPLETED", "REJECTED").contains(status), "单据仍在处理中");
    if (kind.equals("purchase")) check(
      db.rows("select id from inbound_order where purchase_id=? limit 1 for update", id).isEmpty(),
      "采购单仍有关联入库单，请先处理入库单"
    );
    if (kind.equals("outbound")) check(
      db.rows("select order_id from store_order where order_id=? for update", id).isEmpty(),
      "商城订单需要保留客户的订单历史，不能彻底删除"
    );
    if (!status.equals("DRAFT")) {
      var doc = new LinkedHashMap<>(h);
      doc.put("items", items(kind, id));
      doc.put("warehouse", db.one("select code,name from warehouse where id=?", h.get("warehouse_id")));
      if (kind.equals("inbound") && h.get("purchase_id") != null) doc.put(
        "purchase_no",
        db.one("select order_no from purchase_order where id=?", h.get("purchase_id")).get("order_no")
      );
      try {
        db.run(
          "insert into order_history(kind,order_id,order_no,warehouse_id,status,total,completed_at,document) values(?,?,?,?,?,?,?,?)",
          kind,
          id,
          h.get("order_no"),
          h.get("warehouse_id"),
          status,
          h.get("total"),
          h.get("completed_at"),
          json.writeValueAsString(doc)
        );
      } catch (JsonProcessingException e) {
        throw new Rule(500, "历史单据归档失败，本次操作已撤销");
      }
    }
    db.run("delete from " + table + "_item where order_id=?", id);
    check(db.run("delete from " + table + " where id=?", id) == 1, "单据不存在");
  }

  public Object detail(String kind, long id) {
    require(kind, false);
    var h = header(kind, id, false);
    var deleted = db.rows(
      "select t.deleted_at,u.name deleted_by from order_recycle t join sys_user u on u.id=t.deleted_by where t.kind=? and t.order_id=?",
      kind,
      id
    );
    if (!deleted.isEmpty()) {
      require(kind, true);
      h.putAll(deleted.get(0));
    }
    if (!me().can("order") && !kind.equals("stocktake")) allow(
      Set.of("APPROVED", "COMPLETED").contains(h.get("status"))
    );
    if (kind.equals("outbound")) store.attachDetails(id, h);
    h.put("items", items(kind, id));
    return h;
  }

  private List<Map<String, Object>> items(String kind, long id) {
    return db.rows(
      "select i.*,p.name,p.code,p.unit from " +
        kind +
        "_order_item i join product p on p.id=i.product_id where order_id=? order by product_id",
      id
    );
  }

  private void enabled(String table, long id) {
    check(
      !db.rows("select id from " + table + " where id=? and enabled=1 for share", id).isEmpty(),
      "仓库或往来单位不可用"
    );
  }

  private void purchase(long id, long wh) {
    var row = header("purchase", id, true);
    check(
      "APPROVED".equals(row.get("status")) && n(row, "warehouse_id") == wh,
      "请使用同仓库已审核且未完成的采购单"
    );
  }

  private record Balance(long qty, long version) {}

  // A missing inventory row has a zero balance. A recycled row still owns its actual balance.
  private Balance snapshot(long warehouse, long product, Long expected) {
    var rows = db.rows(
      "select id,qty,version from inventory where warehouse_id=? and product_id=? for update",
      warehouse,
      product
    );
    if (!rows.isEmpty()) Recycling.active(db, "inventory", n(rows.get(0), "id"));
    var balance = rows.isEmpty()
      ? new Balance(0, 0)
      : new Balance(n(rows.get(0), "qty"), n(rows.get(0), "version"));
    if (expected != null && expected != balance.version()) throw new Rule(
      409,
      "盘点期间库存已变化，请刷新账面数量并重新盘点"
    );
    return balance;
  }

  @Transactional
  public String save(String kind, Long id, Order form) {
    require(kind, true);
    long wh = form.warehouse_id();
    me().warehouse(wh);
    enabled("warehouse", wh);
    Long partner = form.partner_id();
    switch (kind) {
      case "purchase" -> {
        check(partner != null, "请选择供应商");
        enabled("supplier", partner);
      }
      case "outbound" -> {
        if (partner != null) enabled("customer", partner);
      }
      case "inbound" -> {
        if (partner != null) purchase(partner, wh);
      }
      case "stocktake" -> check(partner == null, "盘点不关联往来单位");
    }
    Map<Long, Long> previousVersions = new HashMap<>();
    String table = kind + "_order",
      link = LINKS.get(kind),
      no;
    if (id == null) {
      no = serial(kind);
      var args = new ArrayList<Object>(List.of(no, wh, me().id()));
      args.add(form.remark());
      if (!link.isEmpty()) args.add(partner);
      id = db.insert(
        "insert into " +
          table +
          " (order_no,warehouse_id,creator,status,total,remark" +
          (link.isEmpty() ? "" : "," + link) +
          ") values (?,?,?,'DRAFT',0,?" +
          (link.isEmpty() ? "" : ",?") +
          ")",
        args.toArray()
      );
    } else {
      var old = header(kind, id, true);
      requireActive(kind, id);
      check("DRAFT".equals(old.get("status")) && n(old, "warehouse_id") == wh, "只能编辑同仓库的草稿");
      no = (String) old.get("order_no");
      if (!link.isEmpty()) db.run("update " + table + " set " + link + "=? where id=?", partner, id);
      if (kind.equals("stocktake")) for (var previous : db.rows(
        "select product_id,book_version from stocktake_order_item where order_id=? for update",
        id
      ))
        previousVersions.put(n(previous, "product_id"), n(previous, "book_version"));
      db.run("delete from " + table + "_item where order_id=?", id);
    }
    var seen = new HashSet<Long>();
    BigDecimal total = BigDecimal.ZERO;
    for (var line : form.items().stream().sorted(Comparator.comparingLong(Line::product_id)).toList()) {
      long pid = line.product_id();
      check(seen.add(pid), "商品不能重复");
      boolean taking = kind.equals("stocktake");
      check(taking || line.qty() > 0, "数量必须大于零");
      var product = db.one(
        "select price,cost from product where id=?" + (taking ? "" : " and enabled=1") + " for share",
        pid
      );
      if (taking) Recycling.active(db, "product", pid);
      BigDecimal price = line.price();
      if (kind.equals("inbound") && partner != null) {
        var p = db.one(
          "select * from purchase_order_item where order_id=? and product_id=? for update",
          partner,
          pid
        );
        check(n(p, "qty") - n(p, "received") >= line.qty(), "超过采购剩余数量");
        price = (BigDecimal) p.get("price");
      } else if (price == null) price = (BigDecimal) product.get(kind.equals("outbound") ? "price" : "cost");
      Long book = null,
        version = null;
      if (taking) {
        Long expected = line.book_version() == null ? previousVersions.get(pid) : line.book_version();
        var balance = snapshot(wh, pid, expected);
        book = balance.qty();
        version = balance.version();
        price = BigDecimal.ZERO;
      }
      total = total.add(price.multiply(BigDecimal.valueOf(line.qty())));
      db.run(
        "insert into " +
          table +
          "_item(order_id,product_id,qty,price,book_qty,book_version) values(?,?,?,?,?,?)",
        id,
        pid,
        line.qty(),
        price,
        book,
        version
      );
    }
    db.run("update " + table + " set total=?,remark=? where id=?", total, form.remark(), id);
    return no;
  }

  @Transactional
  public String act(String kind, long id, String action) {
    if (Set.of("delete", "restore", "purge").contains(action)) return recycle(
      kind,
      new Selection(List.of(id)),
      action
    ).get(0);
    require(kind, !action.equals("confirm"));
    var h = header(kind, id, true);
    requireActive(kind, id);
    String table = kind + "_order",
      state = h.get("status").toString(),
      no = h.get("order_no").toString();
    switch (action) {
      case "submit" -> {
        check(state.equals("DRAFT"), "仅草稿可提交");
        if (kind.equals("stocktake")) for (var line : items(kind, id))
          snapshot(n(h, "warehouse_id"), n(line, "product_id"), n(line, "book_version"));
        db.run("update " + table + " set status='PENDING' where id=?", id);
      }
      case "approve", "reject" -> {
        check(state.equals("PENDING"), "仅待审核单据可审核");
        db.run(
          "update " + table + " set status=?,reviewer=?,reviewed_at=now() where id=?",
          action.equals("approve") ? "APPROVED" : "REJECTED",
          me().id(),
          id
        );
      }
      case "cancel" -> {
        check(Set.of("DRAFT", "PENDING", "APPROVED", "REJECTED").contains(state), "此状态不可取消");
        if (kind.equals("purchase")) check(
          db.num("select count(*) from purchase_order_item where order_id=? and received>0", id) == 0,
          "已部分入库，不可取消"
        );
        db.run("update " + table + " set status='CANCELLED' where id=?", id);
      }
      case "confirm" -> {
        check(!kind.equals("purchase") && state.equals("APPROVED"), "仅已审核的作业单可确认一次");
        execute(kind, id, h, no);
        complete(table, id);
      }
      default -> throw new Rule(400, "操作无效");
    }
    if (kind.equals("outbound")) store.onAction(id, no, action);
    return no;
  }

  private void complete(String table, long id) {
    check(
      db.run(
        "update " +
          table +
          " set status='COMPLETED',executor=?,completed_at=now() where id=? and status='APPROVED'",
        me().id(),
        id
      ) == 1,
      "重复确认"
    );
  }

  private void execute(String kind, long id, Map<String, Object> h, String no) {
    long wh = n(h, "warehouse_id");
    enabled("warehouse", wh);
    Long purchase = (Long) h.get("purchase_id");
    if (purchase != null) purchase(purchase, wh);
    for (var line : items(kind, id)) {
      long pid = n(line, "product_id"),
        qty = n(line, "qty");
      if (!kind.equals("stocktake")) enabled("product", pid);
      else Recycling.active(db, "product", pid);
      if (purchase != null) check(
        db.run(
          """
          update purchase_order_item set received=received+?
          where order_id=? and product_id=? and received+?<=qty
          """,
          qty,
          purchase,
          pid,
          qty
        ) == 1,
        "超过采购剩余数量"
      );
      var inv = stock.lock(wh, pid);
      long change = switch (kind) {
        case "stocktake" -> {
          check(inv.getVersion() == n(line, "book_version"), "盘点期间库存有变化，请重新盘点");
          yield qty - inv.getQty();
        }
        case "inbound" -> qty;
        case "outbound" -> -qty;
        default -> throw new Rule(400, "单据类型错误");
      };
      long release = kind.equals("outbound") ? store.consume(id, inv.getId(), qty) : 0;
      stock.change(inv, change, release, kind, no);
    }
    if (
      purchase != null &&
      db
        .rows("select id from purchase_order_item where order_id=? and received<qty for update", purchase)
        .isEmpty()
    ) complete("purchase_order", purchase);
  }
}
