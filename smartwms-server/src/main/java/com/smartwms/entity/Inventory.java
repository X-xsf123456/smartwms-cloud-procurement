package com.smartwms.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

@Data
@TableName("inventory")
public class Inventory {

  @TableId
  private Long id;

  private long warehouseId, productId, qty, locked, safety, version;
}
