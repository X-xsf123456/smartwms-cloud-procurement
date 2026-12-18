package com.smartwms.service;

import static com.smartwms.common.Rule.allow;
import static com.smartwms.security.Actor.me;

import com.smartwms.mapper.Db;
import com.smartwms.shop.AvatarImage;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class Avatars {

  private final Db db;

  public record Change(@NotNull @Size(max = 350000) String avatar) {}

  public String mine() {
    var rows = db.rows("select jpeg from sys_user_avatar where user_id=?", me().id());
    return rows.isEmpty() ? null : AvatarImage.url((byte[]) rows.get(0).get("jpeg"));
  }

  @Transactional
  public long changeMine(Change form) {
    long id = me().id();
    if (form.avatar.isEmpty()) db.run("delete from sys_user_avatar where user_id=?", id);
    else db.run(
      "insert into sys_user_avatar(user_id,jpeg) values(?,?) on duplicate key update jpeg=values(jpeg)",
      id,
      AvatarImage.validate(form.avatar)
    );
    return id;
  }

  @Transactional
  public void changeCustomer(long customer, Change form) {
    me().need("master");
    allow(me().admin());
    db.one("select id from customer where id=? for share", customer);
    Recycling.active(db, "customer", customer);
    var account = db.one("select id from store_account where customer_id=? for update", customer);
    long id = Db.n(account, "id");
    saveBuyer(id, form.avatar);
    db.run("update store_account set updated_at=current_timestamp where id=?", id);
  }

  // Caller owns the account row lock and has already checked authorization.
  public void saveBuyer(long id, String avatar) {
    if (avatar.isEmpty()) db.run("delete from store_avatar where account_id=?", id);
    else db.run(
      "insert into store_avatar(account_id,jpeg) values(?,?) on duplicate key update jpeg=values(jpeg)",
      id,
      AvatarImage.validate(avatar)
    );
  }
}
