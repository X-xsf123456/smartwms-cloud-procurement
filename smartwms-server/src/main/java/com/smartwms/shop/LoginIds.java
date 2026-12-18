package com.smartwms.shop;

import com.smartwms.common.Rule;
import java.util.Locale;
import java.util.regex.Pattern;

record LoginIds(String username, String phone, String email) {
  private static final Pattern ACCOUNT = Pattern.compile("[a-zA-Z0-9_.-]{3,40}");
  private static final Pattern MOBILE = Pattern.compile("1[3-9][0-9]{9}");
  private static final Pattern EMAIL = Pattern.compile(
    "[a-zA-Z0-9!#$%&'*+/=?^_`{|}~-]+(?:[.][a-zA-Z0-9!#$%&'*+/=?^_`{|}~-]+)*@" +
      "(?:[a-zA-Z0-9](?:[a-zA-Z0-9-]{0,61}[a-zA-Z0-9])?[.])+[a-zA-Z]{2,63}"
  );

  static String account(String input) {
    String s = input.strip();
    Rule.check(ACCOUNT.matcher(s).matches(), "账号须为 3–40 位字母、数字、点、下划线或短横线");
    return s.toLowerCase(Locale.ROOT);
  }

  static String mobile(String input) {
    String s = input.strip().replace(" ", "").replaceFirst("^[+]86", "");
    Rule.check(MOBILE.matcher(s).matches(), "请输入有效的中国大陆手机号");
    return s;
  }

  static String mailbox(String input) {
    String s = input.strip();
    Rule.check(s.length() <= 254 && s.indexOf('@') <= 64 && EMAIL.matcher(s).matches(), "请输入有效的邮箱地址");
    return s.toLowerCase(Locale.ROOT);
  }

  static String normalize(String input) {
    String s = input.strip();
    Rule.check(!s.contains("@"), "邮箱请使用验证码登录");
    if (s.startsWith("+") || s.contains(" ")) return mobile(s);
    return account(s);
  }

  static boolean isMobile(String value) {
    return MOBILE.matcher(value).matches();
  }

  static LoginIds registration(String identifier, String username, String phone, String email) {
    if (identifier != null) {
      Rule.check(username == null && phone == null && email == null, "请勿混用统一输入和独立字段");
      String raw = identifier.strip();
      if (raw.contains("@")) email = raw;
      else if (raw.startsWith("+") || raw.contains(" ") || isMobile(raw)) phone = raw;
      else username = raw;
    }
    String user = username == null || username.isBlank() ? null : account(username);
    String mobile = phone == null || phone.isBlank() ? null : mobile(phone);
    String mail = email == null || email.isBlank() ? null : mailbox(email);
    Rule.check(user != null || mobile != null || mail != null, "请至少填写账号、手机号或邮箱中的一项");
    if (user == null) user = "u_" + java.util.UUID.randomUUID().toString().replace("-", "").substring(0, 14);
    Rule.check(!isMobile(user), "请在手机号栏填写手机号");
    return new LoginIds(user, mobile, mail);
  }
}
