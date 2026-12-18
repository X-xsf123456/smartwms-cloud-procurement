package com.smartwms.common;

public record Result(int code, String message, Object data, long timestamp) {
  public static Result ok(Object data) {
    return new Result(200, "success", data, System.currentTimeMillis());
  }

  public static Result error(int code, String msg) {
    return new Result(code, msg, null, System.currentTimeMillis());
  }
}
