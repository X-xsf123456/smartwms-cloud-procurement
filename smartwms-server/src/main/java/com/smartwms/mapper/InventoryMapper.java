package com.smartwms.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.smartwms.entity.Inventory;
import org.apache.ibatis.annotations.*;

@Mapper
public interface InventoryMapper extends BaseMapper<Inventory> {
  @Select("select * from inventory where warehouse_id=#{wh} and product_id=#{product} for update")
  Inventory lock(long wh, long product);

  @Update(
    """
    update inventory set qty=qty+#{delta},locked=locked+#{freeze},version=version+1
    where id=#{id} and version=#{version} and qty+#{delta}>=locked+#{freeze} and locked+#{freeze}>=0
    """
  )
  int change(long id, long version, long delta, long freeze);
}
