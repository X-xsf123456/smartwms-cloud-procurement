package com.smartwms.security;

import static com.smartwms.common.Rule.allow;

import java.util.List;
import org.springframework.security.core.context.SecurityContextHolder;

public record Actor(
  long id,
  String username,
  String name,
  String role,
  List<String> permissions,
  List<Long> warehouses
) {
  public static Actor me() {
    return (Actor) SecurityContextHolder.getContext().getAuthentication().getPrincipal();
  }

  public boolean admin() {
    return role.equals("SUPER_ADMIN");
  }

  public boolean can(String key) {
    return permissions.contains(key);
  }

  public void need(String key) {
    allow(can(key));
  }

  public void warehouse(long id) {
    allow(admin() || warehouses.contains(id));
  }

  // Only fixed column names and numerical IDs obtained from the database.
  public String scope(String column) {
    return admin()
      ? "1=1"
      : column +
          " in (0" +
          warehouses
            .stream()
            .map(i -> "," + i)
            .reduce("", String::concat) +
          ")";
  }
}
