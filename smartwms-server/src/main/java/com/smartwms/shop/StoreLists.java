package com.smartwms.shop;

import static com.smartwms.common.Rule.check;
import static com.smartwms.mapper.Db.n;

import com.smartwms.common.Rule;
import com.smartwms.mapper.Db;
import com.smartwms.service.StoreOrders;
import com.smartwms.service.StoreOrders.Item;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class StoreLists {

  private final Db db;
  private final StoreOrders store;

  public record Line(@Positive long productId, @Min(1) @Max(9999) int qty) {}

  public record Form(
    @Positive Long id,
    @Positive Integer revision,
    @NotBlank @Size(max = 40) String name,
    @NotEmpty @Size(max = 100) List<@NotNull @Valid Line> items
  ) {}

  public record Version(@Positive int revision) {}

  public record Fill(@NotEmpty @Size(max = 100) List<@NotNull @Valid Item> items) {}

  @Transactional(readOnly = true)
  public List<Map<String, Object>> all(long account) {
    var lists = db.rows(
      "select id,name,revision,updated_at from store_list where account_id=? order by updated_at desc,id desc",
      account
    );
    var grouped = new HashMap<Long, List<Map<String, Object>>>();
    for (var row : db.rows(
      """
      select i.list_id,i.product_id,i.code,i.name,i.unit,i.price,i.qty from store_list_item i
      join store_list l on l.id=i.list_id where l.account_id=? order by i.list_id,i.position_no
      """,
      account
    )) {
      grouped.computeIfAbsent(n(row, "list_id"), k -> new ArrayList<>()).add(row);
    }
    for (var list : lists) list.put("items", grouped.getOrDefault(n(list, "id"), List.of()));
    return lists;
  }

  private void lock(long account) {
    db.one("select id from store_account where id=? for update", account);
  }

  private void verify(long account, long id, Integer revision) {
    var row = db.one("select revision from store_list where id=? and account_id=? for update", id, account);
    if (revision == null || n(row, "revision") != revision) throw new Rule(
      409,
      "清单已在其他页面修改，请刷新后再操作"
    );
  }

  private Map<Long, Map<String, Object>> products(List<Long> ids) {
    check(new HashSet<>(ids).size() == ids.size(), "商品不能重复");
    var products = new HashMap<Long, Map<String, Object>>();
    for (var product : store.catalog(ids)) products.put(n(product, "id"), product);
    if (products.size() != ids.size()) throw new Rule(409, "有商品已下架，请核对清单");
    return products;
  }

  @Transactional
  public long save(long account, Form form) {
    lock(account);
    Long id = form.id();
    if (id != null) verify(account, id, form.revision());
    String name = form.name().strip();
    check(
      db.num(
        "select count(*) from store_list where account_id=? and name=? and id<>?",
        account,
        name,
        id == null ? 0 : id
      ) == 0,
      "已有同名清单，请换一个名称"
    );
    var products = products(form.items().stream().map(Line::productId).toList());
    if (id == null) {
      check(
        db.num("select count(*) from store_list where account_id=?", account) < 30,
        "最多保存 30 份采购清单"
      );
      id = db.insert("insert into store_list(account_id,name) values(?,?)", account, name);
    } else {
      db.run("update store_list set name=?,revision=revision+1 where id=? and account_id=?", name, id, account);
      db.run("delete from store_list_item where list_id=?", id);
    }
    int position = 0;
    for (var line : form.items()) {
      var p = products.get(line.productId());
      db.run(
        "insert into store_list_item(list_id,position_no,product_id,code,name,unit,price,qty) values(?,?,?,?,?,?,?,?)",
        id,
        position++,
        line.productId(),
        p.get("code"),
        p.get("name"),
        p.get("unit"),
        p.get("price"),
        line.qty()
      );
    }
    return id;
  }

  @Transactional
  public void remove(long account, long id, Version version) {
    lock(account);
    verify(account, id, version.revision());
    db.run("delete from store_list where id=? and account_id=?", id, account);
  }

  // Target quantities make a retried request harmless and keep larger existing quantities and favorites.
  @Transactional
  public Object fill(long account, Fill form) {
    lock(account);
    var products = products(form.items().stream().map(Item::productId).toList());
    for (var line : form.items()) {
      var p = products.get(line.productId());
      if (
        ((BigDecimal) p.get("price")).compareTo(line.price()) != 0 || n(p, "available") < line.qty()
      ) throw new Rule(409, p.get("name") + " 的价格或库存已变动，请核对后再补齐");
      db.run(
        """
        insert into store_selection(account_id,product_id,qty) values(?,?,?)
        on duplicate key update qty=greatest(qty,?)
        """,
        account,
        line.productId(),
        line.qty(),
        line.qty()
      );
    }
    return store.selections(account);
  }
}
