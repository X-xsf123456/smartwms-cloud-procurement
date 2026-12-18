package com.smartwms;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

import com.fasterxml.jackson.databind.*;
import com.smartwms.mapper.Db;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(
  properties = {
    "DB_NAME=smartwms_test",
    "spring.profiles.active=dev",
    "wms.prefix=wms-test:",
    "wms.otp-preview=true",
    "server.address=127.0.0.1",
    "STORE_SMS_KEY_ID=",
    "STORE_SMS_KEY_SECRET=",
    "STORE_SMS_TEMPLATE=",
    "STORE_SMS_SIGN=",
    "STORE_SMTP_HOST=",
    "STORE_SMTP_USER=",
    "STORE_SMTP_PASSWORD=",
    "STORE_SMTP_FROM=",
  }
)
@AutoConfigureMockMvc(
  printOnlyOnFailure = false,
  print = org.springframework.boot.test.autoconfigure.web.servlet.MockMvcPrint.NONE
)
class WmsTest {

  @Autowired
  MockMvc mvc;

  @Autowired
  ObjectMapper json;

  @Autowired
  Db db;

  String admin;
  long pid;
  Map<String, Object> product;

  JsonNode request(String token, String path, Object body, int expected) throws Exception {
    var req =
      body == null
        ? get("/api/v1" + path)
        : post("/api/v1" + path)
            .contentType("application/json")
            .content(json.writeValueAsBytes(body));
    if (token != null) req.header("Authorization", "Bearer " + token);
    var res = mvc.perform(req).andReturn().getResponse();
    var r = json.readTree(res.getContentAsByteArray());
    assertEquals(expected, res.getStatus(), path + " " + r.path("message"));
    return r.path("data");
  }

  String login(String user) throws Exception {
    return request(null, "/auth/login", Map.of("username", user, "password", "WmsDemo!2026"), 200)
      .get("token")
      .asText();
  }

  @BeforeEach
  void setup() throws Exception {
    admin = login("admin");
    product = Map.of(
      "name",
      "测试商品",
      "category_id",
      1,
      "code",
      UUID.randomUUID().toString(),
      "enabled",
      true,
      "cost",
      2.31,
      "price",
      5,
      "unit",
      "件"
    );
    pid = request(admin, "/master/product", product, 200).asLong();
  }

  Map<String, Object> form(int qty, Long partner) {
    var data = new HashMap<String, Object>();
    data.put("warehouse_id", 1);
    data.put("partner_id", partner);
    data.put("items", List.of(Map.of("product_id", pid, "qty", qty)));
    return data;
  }

  long draft(String kind, Object form) throws Exception {
    String no = request(admin, "/orders/" + kind, form, 200).asText();
    return db.num("select id from " + kind + "_order where order_no=?", no);
  }

  long approve(String kind, Object form) throws Exception {
    long id = draft(kind, form);
    action(kind, id, "submit", 200);
    action(kind, id, "approve", 200);
    return id;
  }

  void action(String kind, long id, String op, int status) throws Exception {
    request(admin, "/orders/" + kind + "/" + id + "/" + op, Map.of(), status);
  }

  void receive(int qty) throws Exception {
    action("inbound", approve("inbound", form(qty, null)), "confirm", 200);
  }

  long qty() {
    return db.num("select qty from inventory where warehouse_id=1 and product_id=?", pid);
  }

  long flows() {
    return db.num("select count(*) from inventory_transaction where product_id=?", pid);
  }

  String buyer() throws Exception {
    String name = "b" + UUID.randomUUID();
    var data = Map.of("username", name, "name", "测试客户", "password", "StoreTest!01");
    return request(null, "/store/register", data, 200).get("token").asText();
  }

  long address(String buyer) throws Exception {
    return request(
      buyer,
      "/store/addresses",
      Map.of("recipient", "测试收件人", "phone", "10000000000", "address", "测试地址"),
      200
    ).asLong();
  }

  Map<String, Object> basket(String user, int count) throws Exception {
    request(user, "/store/selection", Map.of("productId", pid, "qty", count, "favorite", true), 200);
    return Map.of(
      "addressId",
      address(user),
      "requestId",
      UUID.randomUUID(),
      "items",
      List.of(Map.of("productId", pid, "qty", count, "price", 5))
    );
  }

  long reserved() {
    return db.num("select locked from inventory where warehouse_id=1 and product_id=?", pid);
  }

  long place(String user, int count) throws Exception {
    var data = basket(user, count);
    var no = request(user, "/store/orders", data, 200);
    assertEquals(no, request(user, "/store/orders", data, 200));
    return db.num("select id from outbound_order where order_no=?", no.asText());
  }

  String otp(String token, String contact, String purpose) throws Exception {
    var code = request(
      token,
      token == null ? "/store/code" : "/store/binding-code",
      Map.of("identifier", contact, "purpose", purpose),
      200
    )
      .path("preview")
      .asText("");
    assertTrue(code.matches("[0-9]{6}"));
    return code;
  }

  @Test
  void recycledCustomerRequiresFreshLoginAndKeepsOrders() throws Exception {
    String token = buyer();
    long id = request(token, "/store/me", null, 200).path("customerId").asLong();
    String path = "/master/customer/" + id + "/";
    receive(10);
    long no = place(token, 2);
    request(admin, path + "delete", Map.of(), 400);
    action("outbound", no, "reject", 200);
    request(admin, path + "delete", Map.of(), 200);
    request(token, "/store/me", null, 401);
    request(admin, path + "purge", Map.of(), 400);
    request(admin, path + "restore", Map.of(), 200);
    request(token, "/store/me", null, 401);
    assertEquals(1, db.num("select count(*) from store_order where order_id=?", no));
  }

  @Test
  void recyclePermissionsAndRolesAffectsExistingSessions() throws Exception {
    var manager = login("manager");
    String permission = "/recycle/permissions/6/";
    String role = "/recycle/roles/2/";
    try {
      request(admin, permission + "delete", Map.of(), 200);
      request(manager, "/stats", null, 403);
      request(admin, permission + "restore", Map.of(), 200);
      request(manager, "/stats", null, 200);
      request(admin, role + "delete", Map.of(), 200);
      request(manager, "/auth/me", null, 401);
      request(admin, role + "purge", Map.of(), 400);
      request(admin, role + "restore", Map.of(), 200);
      request(login("manager"), "/auth/me", null, 200);
    } finally {
      if (db.num("select count(*) from record_recycle where kind='permissions' and record_id=6") > 0) request(
        admin,
        permission + "restore",
        Map.of(),
        200
      );
      if (db.num("select count(*) from record_recycle where kind='roles' and record_id=2") > 0) request(
        admin,
        role + "restore",
        Map.of(),
        200
      );
    }
  }

  @Test
  void codeLoginPasswordResetAndSessionRevocation() throws Exception {
    String email = "reset" + pid + "@example.org";
    var original = Map.of("identifier", email, "password", "Original!01", "name", "邮箱客户");
    request(null, "/store/register", original, 400);
    String code = otp(null, email, "register");
    request(null, "/store/code", Map.of("identifier", email, "purpose", "register"), 429);
    var data = new HashMap<String, String>(original);
    data.put("code", code);
    var first = request(null, "/store/register", data, 200);
    String token = first.get("token").asText();
    assertTrue(request(token, "/store/me", null, 200).get("emailVerified").asBoolean());
    request(null, "/store/code-login", Map.of("identifier", email, "code", code), 400);
    String login = otp(null, email, "login");
    request(
      null,
      "/store/reset-password",
      Map.of("identifier", email, "code", login, "password", "NextPassword!1"),
      400
    );
    var input = Map.of("identifier", email, "code", login);
    var second = request(null, "/store/code-login", input, 200);
    request(null, "/store/code-login", input, 400);
    var reset = Map.of("identifier", email, "code", otp(null, email, "reset"), "password", "NextPassword!1");
    request(null, "/store/reset-password", reset, 200);
    request(null, "/store/reset-password", reset, 400);
    request(token, "/store/me", null, 401);
    request(second.get("token").asText(), "/store/me", null, 401);
    request(null, "/store/login", original, 400);
    var username = first.at("/buyer/username").asText();
    request(null, "/store/login", Map.of("identifier", username, "password", original.get("password")), 401);
    assertEquals(
      first.at("/buyer/id"),
      request(null, "/store/login", Map.of("identifier", username, "password", "NextPassword!1"), 200).at(
        "/buyer/id"
      )
    );
  }

  @Test
  void legacyContactRequiresOwnershipProof() throws Exception {
    String token = buyer(),
      phone = "132" + String.format("%08d", pid % 100000000);
    long id = request(token, "/store/me", null, 200).get("id").asLong();
    db.run("insert into store_identity(identifier,kind,account_id) values(?,'phone',?)", phone, id);
    assertFalse(request(token, "/store/me", null, 200).get("phoneVerified").asBoolean());
    for (String purpose : List.of("login", "reset", "register")) {
      request(null, "/store/code", Map.of("identifier", phone, "purpose", purpose), 400);
    }
    request(token, "/store/binding-code", Map.of("identifier", phone, "purpose", "bind"), 400);
    request(null, "/store/code-login", Map.of("identifier", phone, "code", "123456"), 400);
    request(
      null,
      "/store/reset-password",
      Map.of("identifier", phone, "code", "123456", "password", UUID.randomUUID().toString()),
      400
    );
    request(null, "/store/binding-code", Map.of("identifier", phone, "purpose", "bind"), 401);
  }

  @Test
  void codesExpireAfterFiveGuessesAndUnbinding() throws Exception {
    String email = "attempts" + pid + "@example.org";
    String code = otp(null, email, "register");
    String token = request(
      null,
      "/store/register",
      Map.of("identifier", email, "code", code, "password", "StoreTest!01", "name", "新用户"),
      200
    )
      .get("token")
      .asText();
    String good = otp(null, email, "login");
    for (int i = 0; i < 5; i++) request(
      null,
      "/store/code-login",
      Map.of("identifier", email, "code", good.equals("123456") ? "654321" : "123456"),
      400
    );
    request(null, "/store/code-login", Map.of("identifier", email, "code", good), 400);
    String reset = otp(null, email, "reset");
    request(
      token,
      "/store/profile",
      Map.of("name", "新用户", "currentPassword", "StoreTest!01", "email", ""),
      200
    );
    request(
      null,
      "/store/reset-password",
      Map.of("identifier", email, "code", reset, "password", "ResetTest!01"),
      400
    );
  }

  @Test
  void registerWithMobileAndUseAllThreeIdentifiers() throws Exception {
    String phone = "139" + String.format("%08d", pid % 100000000);
    String numeric = "137" + String.format("%08d", pid % 100000000);
    request(
      null,
      "/store/register",
      Map.of("username", numeric, "password", "StoreTest!01", "name", "未验证"),
      400
    );
    var legacyId = request(buyer(), "/store/me", null, 200).get("id").asLong();
    db.run("update store_account set username=? where id=?", numeric, legacyId);
    db.run("update store_identity set identifier=? where account_id=? and kind='username'", numeric, legacyId);
    var legacy = request(null, "/store/login", Map.of("username", numeric, "password", "StoreTest!01"), 200);
    assertEquals(numeric, legacy.at("/buyer/username").asText());
    request(null, "/store/register", Map.of("phone", numeric, "password", "StoreTest!01", "name", "重复"), 409);
    String email = "Buyer+" + pid + "@Example.org";
    String password = "StoreTest!01";
    var registered = request(
      null,
      "/store/register",
      Map.of("phone", "+86 " + phone, "password", password, "name", "手机用户"),
      200
    );
    String token = registered.get("token").asText();
    var user = request(token, "/store/me", null, 200);
    assertEquals(phone, user.get("phone").asText());
    String username = user.get("username").asText();
    assertFalse(username.isBlank());
    request(
      token,
      "/store/profile",
      Map.of(
        "name",
        "手机用户",
        "email",
        email,
        "emailCode",
        otp(token, email, "bind"),
        "currentPassword",
        password
      ),
      200
    );
    for (String key : List.of(phone, "+86 " + phone, username)) {
      var login = request(null, "/store/login", Map.of("identifier", key, "password", password), 200);
      assertEquals(user.get("id"), login.at("/buyer/id"));
    }
    request(null, "/store/login", Map.of("username", phone, "password", "WrongPass"), 401);
    request(null, "/store/register", Map.of("phone", phone, "password", password, "name", "重复"), 409);
    request(
      null,
      "/store/register",
      Map.of("email", email.toLowerCase(Locale.ROOT), "password", password, "name", "重复"),
      409
    );
    request(token, "/store/profile", Map.of("name", "手机用户", "phone", "", "currentPassword", password), 200);
    request(null, "/store/login", Map.of("username", phone, "password", password), 401);
    request(null, "/store/login", Map.of("email", email, "password", password), 400);
    assertEquals(
      user.get("id"),
      request(
        null,
        "/store/code-login",
        Map.of("identifier", email, "code", otp(null, email, "login")),
        200
      ).at("/buyer/id")
    );
  }

  @Test
  void explicitRegistrationFieldsSupportAnyCombination() throws Exception {
    String username = "combined" + pid,
      phone = "135" + String.format("%08d", pid % 100000000),
      email = "combo" + pid + "@example.org",
      password = UUID.randomUUID().toString();
    var form = new HashMap<>(
      Map.of("username", username, "phone", phone, "email", email, "name", "采购用户", "password", password)
    );
    request(null, "/store/register", form, 400);
    form.put("code", otp(null, email, "register"));
    var registered = request(null, "/store/register", form, 200);
    var me = request(registered.get("token").asText(), "/store/me", null, 200);
    assertFalse(me.get("phoneVerified").asBoolean());
    assertTrue(me.get("emailVerified").asBoolean());
    for (var key : List.of(username, phone))
      assertEquals(
        me.get("id"),
        request(null, "/store/login", Map.of("identifier", key, "password", password), 200).at("/buyer/id")
      );
    request(null, "/store/login", Map.of("identifier", email, "password", password), 400);
    request(
      null,
      "/store/register",
      Map.of("identifier", username, "email", email, "name", "无效", "password", password),
      400
    );
  }

  @Test
  void registrationAndContactChangesAreIsolated() throws Exception {
    String email = "User" + pid + "@example.org",
      phone = "138" + String.format("%08d", pid % 100000000);
    String password = "StoreTest!01";
    var account = request(
      null,
      "/store/register",
      Map.of("email", email, "code", otp(null, email, "register"), "name", "邮箱客户", "password", password),
      200
    );
    String token = account.get("token").asText();
    request(null, "/store/login", Map.of("username", email, "password", password), 400);
    String other = buyer();
    var old = request(other, "/store/me", null, 200);
    request(other, "/store/profile", Map.of("name", "修改", "phone", phone), 400);
    request(
      other,
      "/store/profile",
      Map.of("name", "修改", "email", email, "currentPassword", "wrongpassword"),
      400
    );
    request(
      other,
      "/store/profile",
      Map.of("name", "修改", "phone", phone, "email", email, "currentPassword", password),
      409
    );
    assertEquals(old, request(other, "/store/me", null, 200));
    var linked = request(
      other,
      "/store/profile",
      Map.of("name", "修改", "phone", phone, "currentPassword", password),
      200
    );
    assertEquals(phone, linked.get("phone").asText());
    request(
      token,
      "/store/profile",
      Map.of("name", "修改", "username", phone, "currentPassword", password),
      400
    );
    assertEquals(
      old.get("id"),
      request(null, "/store/login", Map.of("identifier", phone, "password", password), 200).at("/buyer/id")
    );
    request(null, "/store/register", Map.of("phone", "1234", "name", "手机", "password", password), 400);
    request(null, "/store/register", Map.of("email", "a@@b.c", "name", "邮箱", "password", password), 400);
    request(null, "/store/register", Map.of("name", "空", "password", password), 400);
  }

  @Test
  void customerViewUsesLiveProfileAndKeepsBusinessData() throws Exception {
    var token = buyer();
    long id = request(token, "/store/me", null, 200).get("customerId").asLong();
    String email = "linked" + pid + "@example.org";
    String phone = "135" + String.format("%08d", pid % 100000000);
    address(token);
    request(
      token,
      "/store/profile",
      Map.of(
        "name",
        "新昵称",
        "phone",
        phone,
        "email",
        email,
        "emailCode",
        otp(token, email, "bind"),
        "currentPassword",
        "StoreTest!01"
      ),
      200
    );
    var row = request(admin, "/customer?q=" + email, null, 200).at("/rows/0");
    assertEquals(id, row.get("id").asLong());
    assertEquals("新昵称", row.get("name").asText());
    assertEquals("测试客户", row.get("archive_name").asText());
    assertEquals(phone, row.get("phone").asText());
    assertFalse(row.has("password_hash"));
    var detail = request(admin, "/customer/" + id, null, 200);
    assertEquals("测试收件人", detail.at("/shipping/recipient").asText());
    assertEquals("10000000000", detail.at("/shipping/phone").asText());
    assertEquals(email, detail.get("email").asText());
    request(login("operator"), "/customer/" + id, null, 403);
    request(token, "/customer/" + id, null, 403);
    request(
      token,
      "/store/profile",
      Map.of("name", "更新", "phone", "", "currentPassword", "StoreTest!01"),
      200
    );
    assertTrue(
      request(admin, "/customer/" + id, null, 200)
        .path("phone")
        .asText("")
        .isEmpty()
    );
  }

  @Test
  void separateStaffAndCustomerAvatars() throws Exception {
    String token = buyer(),
      operator = login("operator");
    long id = request(token, "/store/me", null, 200).get("customerId").asLong();
    String path = "/master/customer/" + id + "/avatar";
    var img = new java.awt.image.BufferedImage(320, 320, java.awt.image.BufferedImage.TYPE_INT_RGB);
    var out = new java.io.ByteArrayOutputStream();
    javax.imageio.ImageIO.write(img, "jpg", out);
    String jpeg = "data:image/jpeg;base64," + Base64.getEncoder().encodeToString(out.toByteArray());
    var change = Map.of("avatar", jpeg);
    var clear = Map.of("avatar", "");
    request(operator, "/auth/avatar", Map.of("avatar", "invalid"), 400);
    request(token, "/auth/avatar", change, 403);
    request(operator, "/auth/avatar", change, 200);
    var mine = request(operator, "/auth/avatar", null, 200);
    assertTrue(mine.asText().startsWith("data:image/jpeg;base64,"));
    assertEquals(mine, request(admin, "/users?q=operator", null, 200).at("/rows/0/avatar"));
    assertNotEquals(mine, request(admin, "/auth/avatar", null, 200));
    request(login("manager"), path, change, 403);
    request(admin, path, change, 200);
    assertEquals(mine, request(token, "/store/me", null, 200).get("avatar"));
    assertEquals(mine, request(admin, "/customer/" + id, null, 200).get("avatar"));
    request(admin, path, clear, 200);
    assertTrue(request(token, "/store/me", null, 200).path("avatar").asText("").isEmpty());
    assertEquals(mine, request(operator, "/auth/avatar", null, 200));
    request(operator, "/auth/avatar", clear, 200);
    assertTrue(request(operator, "/auth/avatar", null, 200).asText("").isEmpty());
  }

  @Test
  void editBuyerProfile() throws Exception {
    String token = buyer();
    var old = request(token, "/store/me", null, 200);
    long recipient = address(token);
    var image = new java.awt.image.BufferedImage(320, 320, java.awt.image.BufferedImage.TYPE_INT_RGB);
    var buffer = new java.io.ByteArrayOutputStream();
    javax.imageio.ImageIO.write(image, "jpg", buffer);
    String jpeg = "data:image/jpeg;base64," + Base64.getEncoder().encodeToString(buffer.toByteArray());
    String account = "New" + UUID.randomUUID();
    var input = Map.of(
      "name",
      "  林小晓  ",
      "username",
      account,
      "currentPassword",
      "StoreTest!01",
      "avatar",
      jpeg
    );
    var saved = request(token, "/store/profile", input, 200);
    assertEquals("林小晓", saved.get("name").asText());
    assertEquals(account.toLowerCase(Locale.ROOT), saved.get("username").asText());
    assertTrue(saved.get("avatar").asText().startsWith("data:image/jpeg;base64,"));
    assertEquals(old.get("customerId"), saved.get("customerId"));
    request(token, "/store/logout", Map.of(), 200);
    request(
      null,
      "/store/login",
      Map.of("username", old.get("username").asText(), "password", "StoreTest!01"),
      401
    );
    String again = request(null, "/store/login", Map.of("username", account, "password", "StoreTest!01"), 200)
      .get("token")
      .asText();
    assertEquals(saved, request(again, "/store/me", null, 200));
    assertEquals(recipient, request(again, "/store/addresses", null, 200).at("/0/id").asLong());
    var renamed = request(again, "/store/profile", Map.of("name", "小林"), 200);
    assertEquals(saved.get("avatar"), renamed.get("avatar"));
    request(again, "/store/profile", Map.of("name", "小林", "avatar", ""), 200);
    assertTrue(request(again, "/store/me", null, 200).get("avatar").isNull());
  }

  @Test
  void invalidProfileChangesRollBack() throws Exception {
    String token = buyer(),
      other = buyer();
    var original = request(token, "/store/me", null, 200);
    var taken = request(other, "/store/me", null, 200).get("username").asText();
    request(
      token,
      "/store/profile",
      Map.of("name", "测试", "username", taken, "currentPassword", "StoreTest!01"),
      409
    );
    request(token, "/store/profile", Map.of("name", "测试", "username", "new-login"), 400);
    request(
      token,
      "/store/profile",
      Map.of("name", "测试", "username", "new-login", "currentPassword", "incorrect"),
      400
    );
    request(token, "/store/profile", Map.of("name", "测试", "avatar", "data:image/jpeg;base64,YWJj"), 400);
    request(token, "/store/profile", Map.of("name", "测试", "avatar", "https://example.org/bad"), 400);
    request(token, "/store/profile", Map.of("name", "测试", "username", "a b"), 400);
    request(token, "/store/profile", Map.of("name", "  "), 400);
    assertEquals(original, request(token, "/store/me", null, 200));
  }

  @Test
  void customerBoundary() throws Exception {
    String a = buyer(),
      b = buyer();
    var catalog = request(null, "/store/catalog", null, 200);
    assertFalse(catalog.get(0).has("cost"));
    request(null, "/store/me", null, 401);
    request(a, "/users", null, 403);
    request(admin, "/store/orders", null, 403);
    request(b, "/store/addresses/" + address(a) + "/remove", Map.of(), 400);
    assertEquals(0, request(b, "/store/addresses", null, 200).size());
    request(a, "/store/logout", Map.of(), 200);
    request(a, "/store/me", null, 401);
  }

  @Test
  void reserveAndCancel() throws Exception {
    receive(9);
    String a = buyer(),
      b = buyer();
    long id = place(a, 6);
    assertEquals(6, reserved());
    assertEquals(9, qty());
    assertEquals(1, request(a, "/store/orders", null, 200).size());
    assertEquals(0, request(b, "/store/orders", null, 200).size());
    request(b, "/store/orders/" + id + "/cancel", Map.of(), 404);
    long inv = db.num("select id from inventory where product_id=?", pid);
    request(admin, "/inventory/" + inv + "/unlock", Map.of("qty", 1), 400);
    action("outbound", approve("outbound", form(4, null)), "confirm", 400);
    request(a, "/store/orders/" + id + "/cancel", Map.of(), 200);
    request(a, "/store/orders/" + id + "/cancel", Map.of(), 400);
    assertEquals(0, reserved());
    assertEquals(9, qty());
    action("outbound", place(a, 4), "reject", 200);
    assertEquals(0, reserved());
  }

  @Test
  void shipAndReceive() throws Exception {
    receive(9);
    String a = buyer();
    long id = place(a, 6);
    assertTrue(request(admin, "/orders/outbound/" + id, null, 200).has("recipient"));
    assertEquals(id, request(admin, "/outbound", null, 200).at("/rows/0/store_id").asLong());
    action("outbound", id, "approve", 200);
    request(a, "/store/orders/" + id + "/cancel", Map.of(), 400);
    action("outbound", id, "confirm", 200);
    assertEquals(0, reserved());
    assertEquals(3, qty());
    action("outbound", id, "delete", 400);
    String path = "/store/orders/" + id + "/receive";
    request(a, path, Map.of(), 400);
    var shipment = Map.of("carrier", "配送中心", "trackingNo", "LAB-12345");
    request(admin, "/shipments/" + id, shipment, 200);
    request(admin, "/shipments/" + id, shipment, 400);
    assertEquals("LAB-12345", request(a, "/store/orders", null, 200).at("/0/tracking_no").asText());
    request(a, path, Map.of(), 200);
    request(a, path, Map.of(), 400);
    action("outbound", id, "delete", 200);
    assertEquals("LAB-12345", request(a, "/store/orders", null, 200).at("/0/tracking_no").asText());
    action("outbound", id, "restore", 200);
    assertEquals(5, request(a, "/store/messages", null, 200).size());
    assertEquals(3, flows());
  }

  @Test
  void priceAndAddressCannotBeForged() throws Exception {
    receive(7);
    String a = buyer(),
      b = buyer();
    var data = new HashMap<>(basket(a, 6));
    data.put("items", List.of(Map.of("productId", pid, "qty", 6, "price", 1)));
    request(a, "/store/orders", data, 400);
    data.put("addressId", address(b));
    request(a, "/store/orders", data, 404);
    assertEquals(0, reserved());
    assertEquals(6, request(a, "/store/selection", null, 200).at("/0/qty").asInt());
    assertEquals(0, request(a, "/store/orders", null, 200).size());
  }

  @Test
  void competingBuyers() throws Exception {
    receive(7);
    String a = buyer(),
      b = buyer();
    var x = basket(a, 6);
    var y = basket(b, 6);
    var pool = Executors.newFixedThreadPool(2);
    var barrier = new CyclicBarrier(2);
    try {
      List<Future<Integer>> checks = new ArrayList<>();
      for (String user : List.of(a, b))
        checks.add(
          pool.submit(() -> {
            barrier.await(5, TimeUnit.SECONDS);
            return mvc
              .perform(
                post("/api/v1/store/orders")
                  .header("Authorization", "Bearer " + user)
                  .contentType("application/json")
                  .content(json.writeValueAsBytes(user.equals(a) ? x : y))
              )
              .andReturn()
              .getResponse()
              .getStatus();
          })
        );
      assertEquals(
        Set.of(200, 400),
        new HashSet<>(List.of(checks.get(0).get(15, TimeUnit.SECONDS), checks.get(1).get(15, TimeUnit.SECONDS)))
      );
      assertEquals(6, reserved());
      assertEquals(7, qty());
    } finally {
      pool.shutdownNow();
    }
  }

  @Autowired
  com.smartwms.service.StoreOrders store;

  @Test
  void customerOrderExpiry() throws Exception {
    receive(10);
    String user = buyer();
    long approved = place(user, 3);
    action("outbound", approved, "approve", 200);
    long pending = place(user, 4);
    store.expire(pending);
    assertEquals(7, reserved());
    db.run(
      "update store_order set created_at=now()-interval 25 hour where order_id in (?,?)",
      pending,
      approved
    );
    assertTrue(store.due().contains(pending));
    action("outbound", pending, "approve", 400);
    store.expire(pending);
    store.expire(pending);
    store.expire(approved);
    assertEquals(3, reserved());
    assertEquals(10, qty());
    assertEquals("CANCELLED", db.one("select status from outbound_order where id=?", pending).get("status"));
    action("outbound", approved, "confirm", 200);
    assertEquals(0, reserved());
    assertEquals(7, qty());
  }

  @Test
  void authentication() throws Exception {
    request(null, "/auth/login", Map.of("username", "admin", "password", "wrong"), 401);
    request(null, "/product", null, 401);
    request(admin, "/auth/logout", Map.of(), 200);
    request(admin, "/auth/me", null, 401);
  }

  @Test
  void permissions() throws Exception {
    String op = login("operator"),
      manager = login("manager");
    request(op, "/master/product", product, 403);
    request(manager, "/users", null, 403);
    request(manager, "/supplier", null, 200);
    request(op, "/inventory?warehouse=2", null, 403);
    request(op, "/orders/inbound", form(1, null), 403);
    var data = form(2, null);
    data.put("warehouse_id", 2);
    long id = approve("inbound", data);
    request(op, "/orders/inbound/" + id + "/confirm", Map.of(), 404);
    long yes = approve("inbound", form(1, null));
    request(op, "/orders/inbound/" + yes + "/confirm", Map.of(), 200);
    assertEquals(1, qty());
  }

  @Test
  void uniqueSku() throws Exception {
    assertTrue(pid > 0);
    request(admin, "/master/product", product, 400);
  }

  @Test
  void recyclePurchasePreservesHistoryAndInventory() throws Exception {
    long p = approve("purchase", form(7, 1L));
    action("purchase", p, "delete", 400);
    long inbound = approve("inbound", form(7, p));
    action("inbound", inbound, "confirm", 200);
    var original = request(admin, "/orders/purchase/" + p, null, 200);
    String q = "?q=" + original.get("order_no").asText();
    action("purchase", p, "delete", 200);
    assertEquals(
      0,
      request(admin, "/purchase" + q, null, 200)
        .get("total")
        .asInt()
    );
    var trash = request(admin, "/purchase" + q + "&deleted=true&status=COMPLETED", null, 200);
    assertEquals(p, trash.at("/rows/0/id").asLong());
    assertTrue(trash.at("/rows/0/deleted_at").isTextual());
    assertEquals(original.get("items"), request(admin, "/orders/purchase/" + p, null, 200).get("items"));
    assertEquals(
      p,
      request(admin, "/orders/inbound/" + inbound, null, 200)
        .get("purchase_id")
        .asLong()
    );
    action("purchase", p, "delete", 409);
    action("purchase", p, "restore", 200);
    action("purchase", p, "restore", 409);
    assertEquals(original, request(admin, "/orders/purchase/" + p, null, 200));
    assertEquals(
      1,
      request(admin, "/purchase" + q, null, 200)
        .get("total")
        .asInt()
    );
    assertEquals(7, qty());
    assertEquals(1, flows());
  }

  @Test
  void recycleBatchIsAtomicAndRejectsStaleChanges() throws Exception {
    long first = draft("purchase", form(1, 1L)),
      second = draft("purchase", form(2, 1L));
    var ids = Map.of("ids", List.of(second, first));
    String batch = "/orders/purchase/batch/";
    request(admin, batch + "delete", Map.of("ids", List.of(first, first)), 400);
    request(admin, batch + "delete", Map.of("ids", List.of()), 400);
    request(
      admin,
      batch + "delete",
      Map.of("ids", java.util.stream.LongStream.rangeClosed(1, 51).boxed().toList()),
      400
    );
    action("purchase", second, "submit", 200);
    request(admin, batch + "delete", ids, 400);
    assertFalse(request(admin, "/orders/purchase/" + first, null, 200).has("deleted_at"));
    action("purchase", second, "reject", 200);
    var result = request(admin, batch + "delete", ids, 200);
    assertEquals(2, result.size());
    for (var ref : result)
      assertEquals(
        1,
        db.num(
          "select count(*) from sys_operation_log where module='purchase' and action='delete' and success=1 and reference_no=?",
          ref.asText()
        )
      );
    action("purchase", first, "submit", 409);
    request(admin, "/orders/purchase/" + first, form(2, 1L), 409);
    action("purchase", second, "restore", 200);
    request(admin, batch + "restore", ids, 409);
    assertTrue(request(admin, "/orders/purchase/" + first, null, 200).has("deleted_at"));
    action("purchase", second, "delete", 200);
    assertEquals(2, request(admin, batch + "restore", ids, 200).size());
    action("purchase", first, "submit", 200);
  }

  @Test
  void recycleEnforcesPermissionsAndWarehouseScope() throws Exception {
    String op = login("operator");
    long first = draft("inbound", form(1, null));
    var elsewhere = form(1, null);
    elsewhere.put("warehouse_id", 2);
    long second = draft("inbound", elsewhere);
    request(op, "/orders/inbound/" + first + "/delete", Map.of(), 403);
    request(op, "/inbound?deleted=true", null, 403);
    String name = "scope" + pid;
    request(
      admin,
      "/users",
      Map.of(
        "username",
        name,
        "password",
        "WmsDemo!2026",
        "name",
        "测试仓管",
        "role_id",
        2,
        "warehouses",
        List.of(1),
        "enabled",
        true
      ),
      200
    );
    String manager = login(name);
    request(manager, "/orders/inbound/batch/delete", Map.of("ids", List.of(first, second)), 404);
    assertFalse(request(admin, "/orders/inbound/" + first, null, 200).has("deleted_at"));
    action("inbound", second, "delete", 200);
    request(manager, "/orders/inbound/" + second + "/restore", Map.of(), 404);
    assertEquals(
      0,
      request(
        manager,
        "/inbound?deleted=true&q=" +
          request(admin, "/orders/inbound/" + second, null, 200)
            .get("order_no")
            .asText(),
        null,
        200
      )
        .get("total")
        .asInt()
    );
    action("inbound", second, "restore", 200);
    long count = draft("stocktake", form(0, null));
    action("stocktake", count, "delete", 200);
    action("stocktake", count, "restore", 200);
  }

  @Test
  void masterBatchRejectsReferencedRowsWithoutPartialRemoval() throws Exception {
    var next = new HashMap<>(product);
    next.put("code", UUID.randomUUID().toString());
    long other = request(admin, "/master/product", next, 200).asLong();
    String path = "/master/product/batch/delete";
    var ids = Map.of("ids", List.of(pid, other));
    request(login("operator"), path, ids, 403);
    request(admin, path, Map.of("ids", List.of(pid, other, Long.MAX_VALUE)), 404);
    assertEquals(
      0,
      db.num("select count(*) from record_recycle where kind='product' and record_id in (?,?)", pid, other)
    );
    assertEquals(2, db.num("select count(*) from product where id in (?,?)", pid, other));
    assertEquals(2, request(admin, path, ids, 200).size());
    assertEquals(2, db.num("select count(*) from product where id in (?,?) and enabled=0", pid, other));
    request(admin, "/master/product/" + pid, product, 409);
    request(admin, "/master/product/batch/restore", ids, 200);
    request(admin, "/master/product/batch/purge", ids, 409);
    draft("purchase", form(2, 1L));
    request(admin, path, ids, 200);
    request(admin, "/master/product/batch/purge", ids, 400);
    assertEquals(
      2,
      db.num("select count(*) from record_recycle where kind='product' and record_id in (?,?)", pid, other)
    );
    request(admin, "/master/product/" + other + "/purge", Map.of(), 200);
    assertEquals(0, db.num("select count(*) from product where id=?", other));
    request(admin, "/master/product/" + pid + "/restore", Map.of(), 200);
  }

  @Test
  void allMastersRecycleWithoutLosingState() throws Exception {
    for (String kind : List.of("category", "supplier", "warehouse", "customer", "product")) {
      var data = new HashMap<>(product);
      var code = UUID.randomUUID().toString();
      data.put("code", code);
      data.put("name", code);
      data.put("enabled", false);
      long id = request(admin, "/master/" + kind, data, 200).asLong();
      var path = "/master/" + kind + "/" + id + "/";
      request(admin, path + "delete", Map.of(), 200);
      request(admin, path + "delete", Map.of(), 409);
      assertEquals(
        0,
        request(admin, "/" + kind + "?q=" + code, null, 200)
          .get("total")
          .asInt()
      );
      var row = request(admin, "/" + kind + "?q=" + code + "&deleted=true&status=0", null, 200).at("/rows/0");
      assertEquals(id, row.path("id").asLong());
      assertTrue(row.hasNonNull("deleted_by"));
      request(admin, path + "restore", Map.of(), 200);
      assertFalse(
        request(admin, "/" + kind + "?q=" + code, null, 200)
          .at("/rows/0/enabled")
          .asBoolean(true)
      );
      request(admin, path + "delete", Map.of(), 200);
      request(admin, path + "purge", Map.of(), 200);
      assertEquals(
        0,
        request(admin, "/" + kind + "?q=" + code + "&deleted=true", null, 200)
          .get("total")
          .asInt()
      );
    }
  }

  @Test
  void purgeOrdersKeepsPostedAmountsAndRelatedDocuments() throws Exception {
    long purchase = approve("purchase", form(4, 1L));
    long receipt = approve("inbound", form(4, purchase));
    action("inbound", receipt, "confirm", 200);
    var totals = request(admin, "/stats", null, 200).get("purchase");
    action("purchase", purchase, "purge", 409);
    action("purchase", purchase, "delete", 200);
    action("purchase", purchase, "purge", 400);
    assertTrue(request(admin, "/orders/purchase/" + purchase, null, 200).has("deleted_at"));
    action("inbound", receipt, "delete", 200);
    action("inbound", receipt, "purge", 200);
    action("purchase", purchase, "purge", 200);
    request(admin, "/orders/purchase/" + purchase, null, 404);
    assertEquals(totals, request(admin, "/stats", null, 200).get("purchase"));
    assertEquals(
      4,
      db.num(
        "select json_extract(document,'$.items[0].qty') from order_history where kind='purchase' and order_id=?",
        purchase
      )
    );
    assertEquals(0, db.num("select count(*) from purchase_order_item where order_id=?", purchase));
    assertEquals(4, qty());
    assertEquals(1, flows());
    long a = draft("purchase", form(1, 1L)),
      b = draft("purchase", form(2, 1L));
    var batch = Map.of("ids", List.of(a, b));
    action("purchase", a, "delete", 200);
    request(admin, "/orders/purchase/batch/purge", batch, 409);
    action("purchase", b, "delete", 200);
    request(admin, "/orders/purchase/batch/purge", batch, 200);
    assertEquals(0, db.num("select count(*) from purchase_order where id in (?,?)", a, b));
  }

  @Test
  void recycledStockCannotBeSoldOrErasedWithBalance() throws Exception {
    receive(5);
    var id = db.num("select id from inventory where product_id=?", pid);
    var path = "/recycle/inventory/" + id + "/";
    request(login("operator"), path + "delete", Map.of(), 403);
    request(admin, "/inventory/" + id + "/lock", Map.of("qty", 1), 200);
    request(admin, path + "delete", Map.of(), 400);
    request(admin, "/inventory/" + id + "/unlock", Map.of("qty", 1), 200);
    request(admin, path + "delete", Map.of(), 200);
    request(admin, "/inventory/" + id + "/safety", Map.of("qty", 1), 409);
    assertEquals(
      0,
      request(admin, "/inventory?product=" + pid, null, 200)
        .path("total")
        .asInt()
    );
    assertEquals(
      5,
      request(admin, "/inventory?product=" + pid + "&deleted=true", null, 200)
        .at("/rows/0/qty")
        .asInt()
    );
    for (var p : request(null, "/store/catalog", null, 200))
      if (p.path("id").asLong() == pid) assertEquals(0, p.path("available").asLong());
    request(admin, path + "purge", Map.of(), 400);
    request(admin, path + "restore", Map.of(), 200);
    action("outbound", approve("outbound", form(5, null)), "confirm", 200);
    long alert = db.num("select id from inventory_alert where inventory_id=?", id);
    var alertPath = "/recycle/alerts/" + alert + "/";
    request(admin, alertPath + "delete", Map.of(), 200);
    request(admin, "/alerts/" + alert + "/handle", Map.of("note", "test"), 409);
    request(admin, alertPath + "restore", Map.of(), 200);
    request(admin, alertPath + "delete", Map.of(), 200);
    request(admin, alertPath + "purge", Map.of(), 200);
    assertEquals(0, db.num("select count(*) from inventory_alert_record where alert_id=?", alert));
    request(admin, path + "delete", Map.of(), 200);
    request(admin, path + "purge", Map.of(), 200);
    assertEquals(0, db.num("select count(*) from inventory where id=?", id));
  }

  @Test
  void purgeFlowPreservesDailyTotals() throws Exception {
    receive(5);
    receive(6);
    var stats = request(admin, "/stats", null, 200);
    var ids = db
      .rows("select id from inventory_transaction where product_id=?", pid)
      .stream()
      .map(row -> Db.n(row, "id"))
      .toList();
    var batch = Map.of("ids", ids);
    var path = "/recycle/transactions/batch/";
    request(admin, path + "delete", batch, 200);
    assertEquals(
      2,
      request(admin, "/transactions?deleted=true&product=" + pid, null, 200)
        .get("total")
        .asInt()
    );
    request(admin, path + "restore", batch, 200);
    request(admin, path + "delete", batch, 200);
    request(admin, path + "purge", batch, 200);
    assertEquals(0, flows());
    assertEquals(11, qty());
    assertEquals(11, db.num("select sum(delta) from inventory_daily_removed where product_id=?", pid));
    var current = request(admin, "/stats", null, 200);
    assertEquals(stats.get("today"), current.get("today"));
    assertEquals(stats.get("trend"), current.get("trend"));
  }

  @Test
  void recycleStaffAndSecuritySettings() throws Exception {
    request(admin, "/recycle/users/1/delete", Map.of(), 400);
    request(admin, "/recycle/roles/1/delete", Map.of(), 400);
    request(admin, "/recycle/permissions/1/delete", Map.of(), 400);
    request(login("operator"), "/logs?deleted=true", null, 403);
    String name = "r" + UUID.randomUUID();
    String secret = UUID.randomUUID().toString();
    long uid = request(
      admin,
      "/users",
      Map.of(
        "username",
        name,
        "name",
        name,
        "password",
        secret,
        "role_id",
        3,
        "enabled",
        true,
        "warehouses",
        List.of(1)
      ),
      200
    ).asLong();
    var credentials = Map.of("username", name, "password", secret);
    var token = request(null, "/auth/login", credentials, 200).get("token").asText();
    var path = "/recycle/users/" + uid + "/";
    request(admin, path + "delete", Map.of(), 200);
    request(token, "/auth/me", null, 401);
    request(null, "/auth/login", credentials, 401);
    request(admin, path + "restore", Map.of(), 200);
    request(null, "/auth/login", credentials, 200);
    request(admin, path + "delete", Map.of(), 200);
    request(admin, path + "purge", Map.of(), 200);
    assertEquals(0, db.num("select count(*) from sys_user where id=?", uid));
    for (var kind : List.of("roles", "permissions", "logs", "logins")) {
      var table = switch (kind) {
        case "roles" -> "sys_role";
        case "permissions" -> "sys_permission";
        case "logs" -> "sys_operation_log";
        default -> "sys_login_log";
      };
      long id = kind.startsWith("log")
        ? db.insert("insert into " + table + "(username,success) values(?,1)", name)
        : db.insert("insert into " + table + "(code,name) values(?,?)", name, name);
      var base = "/recycle/" + kind + "/" + id + "/";
      request(admin, base + "delete", Map.of(), 200);
      assertEquals(
        id,
        request(admin, "/" + kind + "?q=" + name + "&deleted=true", null, 200)
          .at("/rows/0/id")
          .asLong()
      );
      request(admin, base + "restore", Map.of(), 200);
      request(admin, base + "delete", Map.of(), 200);
      request(admin, base + "purge", Map.of(), 200);
      assertEquals(0, db.num("select count(*) from " + table + " where id=?", id));
    }
  }

  @Test
  void purchase() throws Exception {
    long p = approve("purchase", form(10, 1L));
    action("purchase", p, "approve", 400);
    assertEquals(2310, db.num("select total*100 from purchase_order where id=?", p));
    long first = approve("inbound", form(6, p)),
      second = approve("inbound", form(6, p));
    action("inbound", first, "confirm", 200);
    action("inbound", first, "confirm", 400);
    action("inbound", second, "confirm", 400);
    assertEquals(6, qty());
    action("inbound", approve("inbound", form(4, p)), "confirm", 200);
    assertEquals(10, qty());
    assertEquals(2, flows());
    assertEquals("COMPLETED", db.one("select status from purchase_order where id=?", p).get("status"));
  }

  @Test
  void outbound() throws Exception {
    receive(8);
    long id = approve("outbound", form(5, 1L));
    action("outbound", id, "confirm", 200);
    action("outbound", id, "confirm", 400);
    action("outbound", approve("outbound", form(4, null)), "confirm", 400);
    assertEquals(3, qty());
    assertEquals(2, flows());
  }

  @Test
  void rollbackMultipleProducts() throws Exception {
    receive(9);
    var another = new HashMap<>(product);
    another.put("code", UUID.randomUUID().toString());
    long other = request(admin, "/master/product", another, 200).asLong();
    var data = form(1, null);
    data.put("items", List.of(Map.of("product_id", pid, "qty", 1), Map.of("product_id", other, "qty", 2)));
    action("outbound", approve("outbound", data), "confirm", 400);
    assertEquals(9, qty());
    assertEquals(1, flows());
  }

  @Test
  void concurrentOutbound() throws Exception {
    receive(10);
    long a = approve("outbound", form(7, null)),
      b = approve("outbound", form(7, null));
    ExecutorService pool = Executors.newFixedThreadPool(2);
    var barrier = new CyclicBarrier(2);
    try {
      List<Future<Integer>> results = new ArrayList<>();
      for (long id : List.of(a, b))
        results.add(
          pool.submit(() -> {
            barrier.await(5, TimeUnit.SECONDS);
            return mvc
              .perform(
                post("/api/v1/orders/outbound/" + id + "/confirm").header("Authorization", "Bearer " + admin)
              )
              .andReturn()
              .getResponse()
              .getStatus();
          })
        );
      assertEquals(
        Set.of(400, 200),
        new HashSet<>(
          List.of(results.get(0).get(15, TimeUnit.SECONDS), results.get(1).get(15, TimeUnit.SECONDS))
        )
      );
      assertEquals(3, qty());
      assertEquals(2, flows());
    } finally {
      pool.shutdownNow();
    }
  }

  @Test
  void stocktake() throws Exception {
    receive(5);
    long id = approve("stocktake", form(3, null));
    assertEquals(5, qty());
    action("stocktake", id, "confirm", 200);
    action("stocktake", id, "confirm", 400);
    assertEquals(3, qty());
    assertEquals(2, flows());
    id = approve("stocktake", form(4, null));
    receive(1);
    action("stocktake", id, "confirm", 400);
    assertEquals(4, qty());
  }

  @Test
  void alertsAndLocks() throws Exception {
    receive(11);
    long id = db.num("select id from inventory where product_id=?", pid);
    request(admin, "/inventory/" + id + "/lock", Map.of("qty", 5), 200);
    action("outbound", approve("outbound", form(7, null)), "confirm", 400);
    var r = request(admin, "/alerts?product=" + pid + "&status=OPEN", null, 200);
    assertEquals(1, r.get("total").asInt());
    request(admin, "/alerts/" + r.at("/rows/0/id") + "/handle", Map.of("note", "已订货"), 200);
    request(admin, "/inventory/" + id + "/unlock", Map.of("qty", 5), 200);
    assertEquals(
      1,
      request(admin, "/alerts?product=" + pid + "&status=RESOLVED", null, 200)
        .path("total")
        .asInt()
    );
  }

  @Test
  void idempotency() throws Exception {
    String key = UUID.randomUUID().toString();
    for (int expected : new int[] { 200, 409 }) {
      var response = mvc
        .perform(
          post("/api/v1/orders/inbound")
            .header("Authorization", "Bearer " + admin)
            .header("Idempotency-Key", key)
            .contentType("application/json")
            .content(json.writeValueAsBytes(form(1, null)))
        )
        .andReturn()
        .getResponse();
      assertEquals(expected, response.getStatus());
    }
    assertEquals(1, db.num("select count(*) from inbound_order_item where product_id=?", pid));
  }

  @Test
  void disabledUserLosesSession() throws Exception {
    var user = new HashMap<String, Object>();
    String name = "u" + UUID.randomUUID().toString();
    user.put("username", name);
    user.put("name", "临时用户");
    user.put("role_id", 3);
    user.put("warehouses", List.of(1));
    user.put("password", "WmsDemo!2026");
    user.put("enabled", true);
    long id = request(admin, "/users", user, 200).asLong();
    String token = login(name);
    request(token, "/auth/me", null, 200);
    user.put("enabled", false);
    user.remove("password");
    request(admin, "/users/" + id, user, 200);
    request(token, "/auth/me", null, 401);
    request(null, "/auth/login", Map.of("username", name, "password", "WmsDemo!2026"), 401);
    request(admin, "/auth/me", null, 200);
  }

  @Test
  void invisibleDraft() throws Exception {
    long id = draft("inbound", form(2, null));
    request(login("operator"), "/orders/inbound/" + id, null, 403);
    long count = draft("stocktake", form(0, null));
    assertTrue(count > 0);
    assertEquals(0, db.num("select count(*) from inventory where product_id=?", pid));
  }

  @Test
  void stocktakeRejectsOutdatedCountsAtSaveAndSubmit() throws Exception {
    receive(5);
    long id = draft("stocktake", form(4, null));
    String path = "/orders/stocktake/" + id;
    long old = db.num("select version from inventory where product_id=?", pid);
    receive(3);
    var stale = form(4, null);
    stale.put("items", List.of(Map.of("product_id", pid, "qty", 4, "book_version", old)));
    request(admin, path, form(4, null), 409);
    request(admin, "/orders/stocktake", stale, 409);
    request(admin, path, stale, 409);
    assertEquals(5, request(admin, path, null, 200).at("/items/0/book_qty").asInt());
    action("stocktake", id, "submit", 409);
    long current = db.num("select version from inventory where product_id=?", pid);
    var fresh = form(7, null);
    fresh.put("items", List.of(Map.of("product_id", pid, "qty", 7, "book_version", current)));
    request(admin, path, fresh, 200);
    action("stocktake", id, "submit", 200);
    action("stocktake", id, "approve", 200);
    action("stocktake", id, "confirm", 200);
    assertEquals(7, qty());
    assertEquals(3, flows());
  }

  @Test
  void recycledBalanceIsNotAnEmptyBin() throws Exception {
    receive(7);
    long id = db.num("select id from inventory where product_id=?", pid);
    var path = "/recycle/inventory/" + id + "/";
    request(admin, path + "delete", Map.of(), 200);
    try {
      request(admin, "/orders/stocktake", form(0, null), 409);
      assertEquals(7, qty());
    } finally {
      request(admin, path + "restore", Map.of(), 200);
    }
  }

  @Test
  void checkoutRejectsDifferentContentsUnderSameRequestId() throws Exception {
    receive(9);
    var user = buyer();
    var data = basket(user, 3);
    var no = request(user, "/store/orders", data, 200);
    var changed = new HashMap<>(data);
    changed.put("items", List.of(Map.of("productId", pid, "price", 5, "qty", 4)));
    request(user, "/store/orders", changed, 409);
    changed = new HashMap<>(data);
    changed.put("note", "不同的送货要求");
    request(user, "/store/orders", changed, 409);
    changed = new HashMap<>(data);
    changed.put(
      "addressId",
      request(
        user,
        "/store/addresses",
        Map.of("recipient", "另一个收件人", "phone", "10000000001", "address", "另一个地址"),
        200
      ).asLong()
    );
    request(user, "/store/orders", changed, 409);
    assertEquals(no, request(user, "/store/orders", data, 200));
    assertEquals(1, request(user, "/store/orders", null, 200).size());
    assertEquals(3, reserved());
  }

  @Test
  void checkoutRequiresConfirmationOfChangedAddress() throws Exception {
    receive(9);
    var user = buyer();
    var data = new HashMap<>(basket(user, 2));
    var destination = Map.of("recipient", "测试收件人", "phone", "10000000000", "address", "测试地址");
    data.put("destination", destination);
    var modified = new HashMap<String, Object>(destination);
    modified.put("address", "地址已更新");
    modified.put("id", data.get("addressId"));
    request(user, "/store/addresses", modified, 200);
    request(user, "/store/orders", data, 409);
    assertEquals(0, reserved());
    assertEquals(0, request(user, "/store/orders", null, 200).size());
    modified.remove("id");
    data.put("destination", modified);
    var no = request(user, "/store/orders", data, 200);
    assertEquals(no, request(user, "/store/orders", data, 200));
    assertEquals(2, reserved());
  }

  @Test
  void switchingDefaultAddressKeepsExactlyOne() throws Exception {
    var user = buyer();
    long first = address(user);
    long second = address(user);
    var data = new HashMap<String, Object>(
      Map.of(
        "id",
        first,
        "recipient",
        "测试收件人",
        "phone",
        "10000000000",
        "address",
        "测试地址",
        "preferred",
        false
      )
    );
    request(user, "/store/addresses", data, 200);
    var rows = request(user, "/store/addresses", null, 200);
    assertEquals(second, rows.at("/0/id").asLong());
    assertTrue(rows.at("/0/preferred").asBoolean());
    assertFalse(rows.at("/1/preferred").asBoolean());
    data.put("preferred", true);
    request(user, "/store/addresses", data, 200);
    assertEquals(first, request(user, "/store/addresses", null, 200).at("/0/id").asLong());
    data.remove("preferred");
    data.put("address", "只编辑地址，保留默认设置");
    request(user, "/store/addresses", data, 200);
    assertEquals(first, request(user, "/store/addresses", null, 200).at("/0/id").asLong());
    request(user, "/store/addresses/" + first + "/remove", Map.of(), 200);
    assertTrue(request(user, "/store/addresses", null, 200).at("/0/preferred").asBoolean());
  }

  @Test
  void threshold() throws Exception {
    receive(15);
    long id = db.num("select id from inventory where product_id=?", pid);
    request(admin, "/inventory/" + id + "/safety", Map.of("qty", 16), 200);
    assertEquals(
      1,
      request(admin, "/alerts?status=OPEN&product=" + pid, null, 200)
        .path("total")
        .asInt()
    );
  }

  @Test
  void statistics() throws Exception {
    long before = request(admin, "/stats", null, 200).get("qty").asLong();
    receive(11);
    assertEquals(before + 11, request(admin, "/stats", null, 200).get("qty").asLong());
    assertEquals(db.num("select sum(qty) from inventory"), before + 11);
  }

  @Test
  void listsArePrivateAndCannotOverwriteNewerEdits() throws Exception {
    var user = buyer();
    var other = buyer();
    String path = "/store/lists";
    var items = List.of(Map.of("productId", pid, "qty", 3));
    var form = Map.of("name", "办公采购", "items", items);
    request(null, path, null, 401);
    var id = request(user, path, form, 200).asLong();
    request(user, path, form, 400);
    assertTrue(request(other, path, null, 200).isEmpty());
    var current = request(user, path, null, 200);
    assertEquals(5, current.at("/0/items/0/price").asInt());
    assertEquals(3, current.at("/0/items/0/qty").asInt());
    var edit = Map.of("id", id, "revision", 1, "name", "每周补货", "items", items);
    String removal = path + "/" + id + "/remove";
    request(other, path, edit, 404);
    request(other, removal, Map.of("revision", 1), 404);
    request(user, path, edit, 200);
    request(user, path, edit, 409);
    request(user, removal, Map.of("revision", 1), 409);
    assertEquals("每周补货", request(user, path, null, 200).at("/0/name").asText());
    request(user, removal, Map.of("revision", 2), 200);
    assertTrue(request(user, path, null, 200).isEmpty());
    assertEquals(0, db.num("select count(*) from store_list_item where list_id=?", id));
  }

  @Test
  void listRetainsArchivedProductsAndValidatesLines() throws Exception {
    var user = buyer();
    String path = "/store/lists";
    var line = Map.of("productId", pid, "qty", 2);
    request(user, path, Map.of("name", "示例", "items", List.of(line, line)), 400);
    request(user, path, Map.of("name", "示例", "items", List.of(Map.of("productId", pid, "qty", 0))), 400);
    request(user, path, Map.of("name", "常买", "items", List.of(line)), 200);
    request(admin, "/master/product/batch/delete", Map.of("ids", List.of(pid)), 200);
    request(user, path, Map.of("name", "下架", "items", List.of(line)), 409);
    request(admin, "/master/product/" + pid + "/purge", Map.of(), 200);
    assertEquals(product.get("code"), request(user, path, null, 200).at("/0/items/0/code").asText());
  }

  @Test
  void fillCartIsAtomicAndOnlyTopsUp() throws Exception {
    receive(10);
    var user = buyer();
    String path = "/store/selection/fill";
    var item = Map.of("productId", pid, "qty", 4, "price", 5);
    var data = Map.of("items", List.of(item));
    request(user, "/store/selection", Map.of("productId", pid, "qty", 1, "favorite", true), 200);
    var other = new HashMap<>(product);
    other.put("code", UUID.randomUUID().toString());
    long id = request(admin, "/master/product", other, 200).asLong();
    request(user, path, Map.of("items", List.of(item, Map.of("productId", id, "qty", 1, "price", 5))), 409);
    request(user, path, Map.of("items", List.of(Map.of("productId", pid, "qty", 4, "price", 4))), 409);
    request(user, path, Map.of("items", List.of(item, item)), 400);
    assertEquals(1, request(user, "/store/selection", null, 200).at("/0/qty").asInt());
    request(user, path, data, 200);
    var result = request(user, path, data, 200);
    assertEquals(4, result.at("/0/qty").asInt());
    assertTrue(result.at("/0/favorite").asBoolean());
    request(user, path, Map.of("items", List.of(Map.of("productId", pid, "qty", 2, "price", 5))), 200);
    assertEquals(4, request(user, "/store/selection", null, 200).at("/0/qty").asInt());
    assertEquals(10, qty());
    assertEquals(0, reserved());
  }
}
