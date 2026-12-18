package com.smartwms.shop;

import com.smartwms.common.Rule;
import java.util.Map;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class OtpDelivery {

  private final Environment env;

  private String setting(String key) {
    return env.getProperty("STORE_" + key, "");
  }

  boolean preview(String to) {
    return (
      to.contains("@") &&
      env.acceptsProfiles(Profiles.of("dev & !prod")) &&
      env.getProperty("wms.otp-preview", Boolean.class, false) &&
      "127.0.0.1".equals(env.getProperty("server.address")) &&
      Stream.of("SMTP_HOST", "SMTP_USER", "SMTP_PASSWORD", "SMTP_FROM").allMatch(k -> setting(k).isBlank())
    );
  }

  void requireChannel() {
    if (
      Stream.of("SMTP_HOST", "SMTP_USER", "SMTP_PASSWORD").anyMatch(k -> setting(k).isBlank())
    ) throw new Rule(503, "邮件服务尚未配置，请联系管理员");
  }

  void deliver(String to, String code, String purpose) {
    try {
      mail(to, code, purpose);
    } catch (Exception ignored) {
      // Provider exceptions can contain recipients, credentials or request payloads.
      throw new Rule(503, "验证码发送失败，请稍后再试");
    }
  }

  private void mail(String to, String code, String purpose) {
    var sender = new JavaMailSenderImpl();
    sender.setHost(setting("SMTP_HOST"));
    String port = setting("SMTP_PORT");
    sender.setPort(port.isBlank() ? 465 : Integer.parseInt(port));
    sender.setUsername(setting("SMTP_USER"));
    sender.setPassword(setting("SMTP_PASSWORD"));
    sender.setDefaultEncoding("UTF-8");
    boolean ssl = sender.getPort() == 465;
    sender
      .getJavaMailProperties()
      .putAll(
        Map.of(
          "mail.smtp.auth",
          "true",
          "mail.smtp.ssl.enable",
          String.valueOf(ssl),
          "mail.smtp.starttls.enable",
          String.valueOf(!ssl),
          "mail.smtp.starttls.required",
          String.valueOf(!ssl),
          "mail.smtp.ssl.checkserveridentity",
          "true",
          "mail.smtp.connectiontimeout",
          "3500",
          "mail.smtp.timeout",
          "5000",
          "mail.smtp.writetimeout",
          "5000"
        )
      );
    var msg = new SimpleMailMessage();
    msg.setFrom(setting("SMTP_FROM").isBlank() ? setting("SMTP_USER") : setting("SMTP_FROM"));
    msg.setTo(to);
    String action = switch (purpose) {
      case "register" -> "注册账号";
      case "bind" -> "绑定邮箱";
      case "reset" -> "重置密码";
      default -> "登录";
    };
    msg.setSubject("云仓优选 · " + action + "验证码");
    msg.setText(
      "您正在云仓优选" +
        action +
        "，验证码为 " +
        code +
        "，5 分钟内有效。请勿向他人透露。如非本人操作，请忽略此邮件。"
    );
    sender.send(msg);
  }
}
