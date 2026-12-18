package com.smartwms.common;

import lombok.Getter;

@Getter
public class Rule extends RuntimeException {

  private final int code;

  public Rule(int code, String msg) {
    super(msg);
    this.code = code;
  }

  public static void check(boolean ok, String msg) {
    if (!ok) throw new Rule(400, msg);
  }

  public static void allow(boolean ok) {
    if (!ok) throw new Rule(403, "没有该操作或仓库权限");
  }
}
