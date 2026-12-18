package com.smartwms.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.util.*;

public class Forms {

  public record Master(
    @NotBlank @Size(max = 50) String code,
    @NotBlank @Size(max = 100) String name,
    @NotNull Boolean enabled,
    @Size(max = 500) String remark,
    String address,
    String contact,
    String phone,
    String kind,
    @PositiveOrZero Long capacity,
    String credit_code,
    Long parent_id,
    Long category_id,
    String barcode,
    String unit,
    String spec,
    @PositiveOrZero @Digits(integer = 12, fraction = 2) BigDecimal cost,
    @PositiveOrZero @Digits(integer = 12, fraction = 2) BigDecimal price,
    String image
  ) {}

  public record Account(
    @NotBlank @Pattern(regexp = "[a-zA-Z0-9_.-]{3,40}") String username,
    @NotBlank @Size(max = 60) String name,
    @NotNull Boolean enabled,
    String password,
    @Min(1) @Max(3) long role_id,
    @NotNull List<@NotNull @Positive Long> warehouses
  ) {}

  public record Grants(@NotEmpty Set<@NotNull @Positive Long> permissions) {}

  public record Line(
    @Positive long product_id,
    @NotNull @Min(0) @Max(1000000000) Long qty,
    @PositiveOrZero Long book_version,
    @PositiveOrZero @Digits(integer = 12, fraction = 2) BigDecimal price
  ) {}

  public record Order(
    @Positive long warehouse_id,
    @Positive Long partner_id,
    @Size(max = 500) String remark,
    @NotEmpty @Size(max = 200) List<@Valid @NotNull Line> items
  ) {}

  public record Selection(@NotEmpty @Size(max = 50) List<@NotNull @Positive Long> ids) {
    public List<Long> sortedIds() {
      com.smartwms.common.Rule.check(new HashSet<>(ids).size() == ids.size(), "请勿重复选择同一条记录");
      return ids.stream().sorted().toList();
    }
  }

  public record Adjustment(@NotNull @Min(0) @Max(1000000000) Long qty) {}

  public record Note(@NotBlank @Size(max = 200) String note) {}
}
