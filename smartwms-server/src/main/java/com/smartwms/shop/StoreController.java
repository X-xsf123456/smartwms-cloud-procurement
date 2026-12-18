package com.smartwms.shop;

import com.smartwms.common.Result;
import com.smartwms.service.StoreOrders;
import com.smartwms.service.StoreOrders.*;
import com.smartwms.shop.StoreAccounts.*;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/store")
@RequiredArgsConstructor
public class StoreController {

  private final StoreAccounts accounts;
  private final StoreCodes codes;
  private final StoreLists lists;

  @PostMapping("/code")
  public Result code(
    @RequestBody @Valid StoreCodes.Request form,
    jakarta.servlet.http.HttpServletRequest request
  ) {
    return Result.ok(codes.send(form, null, request.getRemoteAddr()));
  }

  @PostMapping("/binding-code")
  public Result bindingCode(
    @AuthenticationPrincipal Buyer buyer,
    @RequestBody @Valid StoreCodes.Request form,
    jakarta.servlet.http.HttpServletRequest request
  ) {
    return Result.ok(codes.send(form, buyer.id(), request.getRemoteAddr()));
  }

  @PostMapping("/code-login")
  public Result codeLogin(@RequestBody @Valid CodeLogin form) {
    return Result.ok(accounts.codeLogin(form));
  }

  @PostMapping("/reset-password")
  public Result reset(@RequestBody @Valid Reset form) {
    accounts.reset(form);
    return Result.ok(null);
  }

  private final StoreOrders service;

  @GetMapping("/catalog")
  public Result catalog() {
    return Result.ok(service.catalog());
  }

  @PostMapping("/register")
  public Result register(@RequestBody @Valid Credentials form) {
    return Result.ok(accounts.register(form));
  }

  @PostMapping("/login")
  public Result login(@RequestBody @Valid Login form) {
    return Result.ok(accounts.login(form));
  }

  @PostMapping("/logout")
  public Result logout(@RequestAttribute("storeKey") String key) {
    accounts.logout(key);
    return Result.ok(null);
  }

  @GetMapping("/policy")
  public Result policy() {
    return Result.ok(service.holdHours());
  }

  @GetMapping("/me")
  public Result me(@AuthenticationPrincipal Buyer b) {
    return Result.ok(accounts.profile(b));
  }

  @PostMapping("/profile")
  public Result update(@AuthenticationPrincipal Buyer b, @RequestBody @Valid Profile f) {
    return Result.ok(accounts.update(b.id(), f));
  }

  @GetMapping("/addresses")
  public Result addresses(@AuthenticationPrincipal Buyer b) {
    return Result.ok(accounts.addresses(b.id()));
  }

  @PostMapping("/addresses")
  public Result save(@AuthenticationPrincipal Buyer b, @RequestBody @Valid Address form) {
    return Result.ok(accounts.saveAddress(b.id(), form));
  }

  @PostMapping("/addresses/{id}/remove")
  public Result remove(@AuthenticationPrincipal Buyer b, @PathVariable long id) {
    accounts.remove(b.id(), id);
    return Result.ok(null);
  }

  @GetMapping("/selection")
  public Result selections(@AuthenticationPrincipal Buyer b) {
    return Result.ok(service.selections(b.id()));
  }

  @PostMapping("/selection")
  public Result select(@AuthenticationPrincipal Buyer b, @RequestBody @Valid Choice form) {
    service.select(b.id(), form);
    return Result.ok(null);
  }

  @GetMapping("/lists")
  public Result lists(@AuthenticationPrincipal Buyer buyer) {
    return Result.ok(lists.all(buyer.id()));
  }

  @PostMapping("/lists")
  public Result saveList(@AuthenticationPrincipal Buyer buyer, @RequestBody @Valid StoreLists.Form form) {
    return Result.ok(lists.save(buyer.id(), form));
  }

  @PostMapping("/lists/{id}/remove")
  public Result removeList(
    @AuthenticationPrincipal Buyer buyer,
    @PathVariable long id,
    @RequestBody @Valid StoreLists.Version version
  ) {
    lists.remove(buyer.id(), id, version);
    return Result.ok(null);
  }

  @PostMapping("/selection/fill")
  public Result fill(@AuthenticationPrincipal Buyer buyer, @RequestBody @Valid StoreLists.Fill form) {
    return Result.ok(lists.fill(buyer.id(), form));
  }

  @GetMapping("/orders")
  public Result orders(@AuthenticationPrincipal Buyer b) {
    return Result.ok(service.orders(b.id()));
  }

  @PostMapping("/orders")
  public Result checkout(@AuthenticationPrincipal Buyer b, @RequestBody @Valid Checkout form) {
    return Result.ok(service.checkout(b, form));
  }

  @PostMapping("/orders/{id}/cancel")
  public Result cancel(@AuthenticationPrincipal Buyer b, @PathVariable long id) {
    service.cancel(b.id(), id);
    return Result.ok(null);
  }

  @PostMapping("/orders/{id}/receive")
  public Result receive(@AuthenticationPrincipal Buyer b, @PathVariable long id) {
    service.receive(b.id(), id);
    return Result.ok(null);
  }

  @GetMapping("/messages")
  public Result messages(@AuthenticationPrincipal Buyer b) {
    return Result.ok(service.messages(b.id()));
  }

  @PostMapping("/messages/read")
  public Result read(@AuthenticationPrincipal Buyer b) {
    service.read(b.id());
    return Result.ok(null);
  }
}
