package com.smartwms.exception;

import com.smartwms.common.*;
import org.springframework.dao.*;
import org.springframework.http.*;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.BindException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestControllerAdvice
public class Errors {

  @ExceptionHandler(Exception.class)
  public ResponseEntity<Result> handle(Exception e) {
    int code = 400;
    String msg = "请求参数不正确";
    if (e instanceof Rule r) {
      code = r.getCode();
      msg = r.getMessage();
    } else if (e instanceof org.springframework.web.servlet.resource.NoResourceFoundException) {
      code = 404;
      msg = "接口不存在";
    } else if (e instanceof org.springframework.web.HttpRequestMethodNotSupportedException) {
      code = 405;
      msg = "请求方法不受支持";
    } else if (e instanceof java.time.format.DateTimeParseException) {
      msg = "无效日期";
    } else if (e instanceof DuplicateKeyException) msg = "编号、名称或条码重复";
    else if (e instanceof DataIntegrityViolationException) msg = "字段超限或数据已被引用";
    else if (e instanceof ConcurrencyFailureException) {
      code = 409;
      msg = "数据正在变更，请刷新重试";
    } else if (
      !(
        e instanceof BindException ||
        e instanceof HttpMessageNotReadableException ||
        e instanceof MethodArgumentTypeMismatchException ||
        e instanceof IllegalArgumentException ||
        e instanceof MissingServletRequestParameterException
      )
    ) {
      code = 500;
      msg = "服务异常，请检查服务状态";
      org.slf4j.LoggerFactory.getLogger(Errors.class).error(
        "Request failed: {} at {}",
        e.getClass().getName(),
        e.getStackTrace()[0]
      );
    }
    return ResponseEntity.status(code).body(Result.error(code, msg));
  }
}
