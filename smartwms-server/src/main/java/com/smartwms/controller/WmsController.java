package com.smartwms.controller;

import com.smartwms.common.Result;
import com.smartwms.dto.Forms.*;
import com.smartwms.service.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class WmsController {

  private final Masters masters;
  private final Recycling recycling;
  private final Orders orders;
  private final StoreOrders store;

  @PostMapping("/shipments/{id}")
  public Result ship(@PathVariable long id, @RequestBody @Valid StoreOrders.Shipment form) {
    return Result.ok(store.ship(id, form));
  }

  private final Stock stock;
  private final Queries queries;
  private final Reports reports;

  @GetMapping("/{kind}")
  public Result list(
    @PathVariable String kind,
    @RequestParam(required = false) String q,
    @RequestParam(required = false) Long warehouse,
    @RequestParam(required = false) Long product,
    @RequestParam(required = false) Long partner,
    @RequestParam(required = false) String status,
    @RequestParam(required = false) String from,
    @RequestParam(required = false) String to,
    @RequestParam(defaultValue = "false") boolean deleted,
    @RequestParam(defaultValue = "1") int page,
    @RequestParam(defaultValue = "15") int size
  ) {
    return Result.ok(
      queries.list(
        kind,
        new Queries.Filter(q, warehouse, product, partner, status, from, to, page, size, deleted)
      )
    );
  }

  private final Avatars avatars;

  @GetMapping("/customer/{id}")
  public Result customer(@PathVariable long id) {
    return Result.ok(queries.customer(id));
  }

  @GetMapping("/customer/options")
  public Result customerOptions() {
    return Result.ok(queries.customerOptions());
  }

  @PostMapping("/master/customer/{id}/avatar")
  public Result customerAvatar(@PathVariable long id, @RequestBody @Valid Avatars.Change form) {
    avatars.changeCustomer(id, form);
    return Result.ok(id);
  }

  @GetMapping("/stats")
  public Result stats(@RequestParam(required = false) Long warehouse) {
    return Result.ok(reports.report(warehouse));
  }

  @GetMapping("/orders/{kind}/{id}")
  public Result detail(@PathVariable String kind, @PathVariable long id) {
    return Result.ok(orders.detail(kind, id));
  }

  @GetMapping("/alerts/{id}/history")
  public Result history(@PathVariable long id) {
    return Result.ok(stock.history(id));
  }

  @PostMapping({ "/master/{kind}", "/master/{kind}/{id}" })
  public Result save(
    @PathVariable String kind,
    @PathVariable(required = false) Long id,
    @Valid @RequestBody Master form
  ) {
    return Result.ok(masters.save(kind, id, form));
  }

  public record Batch(@NotEmpty @Size(max = 500) List<@Valid @NotNull Master> rows) {}

  @PostMapping("/products/import")
  public Result upload(@Valid @RequestBody Batch batch) {
    return Result.ok(masters.importProducts(batch.rows));
  }

  @PostMapping({
    "/master/{kind:product|warehouse|category|supplier|customer}/batch/{action:delete|restore|purge}",
    "/recycle/{kind}/batch/{action:delete|restore|purge}",
  })
  public Result removeBatch(
    @PathVariable String kind,
    @PathVariable String action,
    @Valid @RequestBody Selection selection
  ) {
    return Result.ok(recycling.apply(kind, selection, action));
  }

  @PostMapping({
    "/master/{kind:product|warehouse|category|supplier|customer}/{id:[0-9]+}/{action:delete|restore|purge}",
    "/recycle/{kind}/{id:[0-9]+}/{action:delete|restore|purge}",
  })
  public Result remove(@PathVariable String kind, @PathVariable long id, @PathVariable String action) {
    return Result.ok(recycling.apply(kind, new Selection(List.of(id)), action).get(0));
  }

  @PostMapping({ "/users", "/users/{id}" })
  public Result user(@PathVariable(required = false) Long id, @Valid @RequestBody Account form) {
    return Result.ok(masters.user(id, form));
  }

  @PostMapping("/roles/{id}")
  public Result role(@PathVariable long id, @Valid @RequestBody Grants form) {
    masters.grants(id, form);
    return Result.ok(id);
  }

  @PostMapping({ "/orders/{kind}", "/orders/{kind}/{id}" })
  public Result order(
    @PathVariable String kind,
    @PathVariable(required = false) Long id,
    @Valid @RequestBody Order form
  ) {
    return Result.ok(orders.save(kind, id, form));
  }

  @PostMapping("/orders/{kind}/batch/{action:delete|restore|purge}")
  public Result recycleBatch(
    @PathVariable String kind,
    @PathVariable String action,
    @Valid @RequestBody Selection selection
  ) {
    return Result.ok(orders.recycle(kind, selection, action));
  }

  @PostMapping("/orders/{kind}/{id}/{action}")
  public Result act(@PathVariable String kind, @PathVariable long id, @PathVariable String action) {
    return Result.ok(orders.act(kind, id, action));
  }

  @PostMapping("/inventory/{id}/{action}")
  public Result adjust(
    @PathVariable long id,
    @PathVariable String action,
    @Valid @RequestBody Adjustment form
  ) {
    return Result.ok(stock.adjust(id, action, form.qty()));
  }

  @PostMapping("/alerts/{id}/handle")
  public Result handle(@PathVariable long id, @Valid @RequestBody Note form) {
    stock.handle(id, form.note());
    return Result.ok(id);
  }
}
