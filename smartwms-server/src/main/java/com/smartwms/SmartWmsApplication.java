package com.smartwms;

import org.springframework.boot.*;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@EnableScheduling
@SpringBootApplication(
  exclude = org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration.class
)
public class SmartWmsApplication {

  public static void main(String[] args) {
    SpringApplication.run(SmartWmsApplication.class, args);
  }
}
