package com.smartwms.shop;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.smartwms.common.Rule;
import com.smartwms.mapper.Db;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.mock.env.MockEnvironment;

class OtpDeliveryTest {

  @Test
  void productionWithoutChannelsFailsClosedEvenIfPreviewFlagIsSet() {
    var env = new MockEnvironment()
      .withProperty("server.address", "127.0.0.1")
      .withProperty("wms.otp-preview", "true");
    env.setActiveProfiles("prod");
    var delivery = new OtpDelivery(env);
    var codes = new StoreCodes(mock(Db.class), delivery, mock(StringRedisTemplate.class));
    for (String value : java.util.List.of("13000000000", "test@example.org")) {
      assertFalse(delivery.preview(value));
      var error = assertThrows(Rule.class, () ->
        codes.send(new StoreCodes.Request(value, "register"), null, "127.0.0.1")
      );
      assertEquals(value.contains("@") ? 503 : 400, error.getCode());
    }
  }

  @Test
  void previewOnlyWorksForUnconfiguredLocalDevelopmentChannels() {
    var env = new MockEnvironment().withProperty("server.address", "127.0.0.1");
    env.setActiveProfiles("dev");
    var delivery = new OtpDelivery(env);
    assertFalse(delivery.preview("test@example.org"));
    env.setProperty("wms.otp-preview", "true");
    assertTrue(delivery.preview("test@example.org"));
    var codes = new StoreCodes(mock(Db.class), delivery, mock(StringRedisTemplate.class));
    assertEquals(
      403,
      assertThrows(Rule.class, () ->
        codes.send(new StoreCodes.Request("test@example.org", "register"), null, "192.0.2.1")
      ).getCode()
    );
    env.setProperty("STORE_SMTP_HOST", "smtp.example.org");
    assertFalse(delivery.preview("test@example.org"));
    assertFalse(delivery.preview("13000000000"));
    env.setProperty("server.address", "0.0.0.0");
    assertFalse(delivery.preview("13000000000"));
  }
}
