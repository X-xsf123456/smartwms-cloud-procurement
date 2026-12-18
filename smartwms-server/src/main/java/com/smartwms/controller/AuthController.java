package com.smartwms.controller;

import com.smartwms.common.Result;
import com.smartwms.security.*;
import com.smartwms.service.Avatars;
import com.smartwms.service.Cache;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class AuthController {

  private final Auth auth;
  private final Cache cache;

  public record Login(@NotBlank @Size(max = 40) String username, @NotBlank @Size(max = 72) String password) {}

  @PostMapping("/login")
  public Result login(@Valid @RequestBody Login form) {
    return Result.ok(auth.login(form.username, form.password));
  }

  @GetMapping("/me")
  public Result me() {
    return Result.ok(Actor.me());
  }

  private final Avatars avatars;

  @GetMapping("/avatar")
  public Result myAvatar() {
    return Result.ok(avatars.mine());
  }

  @PostMapping("/avatar")
  public Result changeAvatar(@Valid @RequestBody Avatars.Change form) {
    return Result.ok(avatars.changeMine(form));
  }

  @PostMapping("/logout")
  public Result logout(@RequestAttribute("session") String session) {
    cache.forget(session);
    return Result.ok(null);
  }
}
