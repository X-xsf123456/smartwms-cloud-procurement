package com.smartwms.mapper;

import com.smartwms.common.Rule;
import java.sql.Statement;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class Db {

  private final JdbcTemplate jdbc;

  public int run(String sql, Object... args) {
    return jdbc.update(sql, args);
  }

  public long insert(String sql, Object... args) {
    var key = new GeneratedKeyHolder();
    jdbc.update(c -> {
      var ps = c.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
      for (int i = 0; i < args.length; i++) ps.setObject(i + 1, args[i]);
      return ps;
    }, key);
    return Objects.requireNonNull(key.getKey()).longValue();
  }

  public List<Map<String, Object>> rows(String sql, Object... args) {
    return jdbc.queryForList(sql, args);
  }

  public Map<String, Object> one(String sql, Object... args) {
    var list = rows(sql, args);
    if (list.isEmpty()) throw new Rule(404, "记录不存在");
    return list.get(0);
  }

  public long num(String sql, Object... args) {
    return jdbc.queryForObject(sql, Long.class, args);
  }

  public static long n(Map<String, Object> row, String key) {
    return ((Number) row.get(key)).longValue();
  }

  public record Page(List<Map<String, Object>> rows, long total) {}

  public Page page(String sql, List<Object> args, int page, int size, boolean recycled) {
    Rule.check(page > 0 && size > 0 && size <= 500, "分页参数超限");
    var total = num("select count(*) from (" + sql + ") t", args.toArray());
    String order = recycled ? "deleted_at desc,id desc" : "id desc";
    return new Page(
      rows(sql + " order by " + order + " limit " + size + " offset " + (page - 1L) * size, args.toArray()),
      total
    );
  }
}
