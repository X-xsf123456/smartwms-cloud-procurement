package com.smartwms.task;

import com.smartwms.service.StoreOrders;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class StoreExpiry {

  private final StoreOrders store;

  // Each expiry rechecks the header under its own transaction, including on competing scheduler nodes.
  @Scheduled(initialDelay = 60000, fixedDelay = 60000)
  public void scan() {
    for (long id : store.due()) store.expire(id);
  }
}
