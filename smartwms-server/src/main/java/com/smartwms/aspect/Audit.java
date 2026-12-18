package com.smartwms.aspect;

import static com.smartwms.security.Actor.me;

import com.smartwms.common.*;
import com.smartwms.mapper.Db;
import com.smartwms.service.Cache;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Collections;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.*;
import org.springframework.stereotype.Component;

@Component
@Aspect
@RequiredArgsConstructor
public class Audit {

  private final Db db;
  private final Cache cache;
  private final HttpServletRequest request;

  @Around(
    "execution(* com.smartwms.controller.*.*(..)) && @annotation(org.springframework.web.bind.annotation.PostMapping)"
  )
  public Object capture(ProceedingJoinPoint call) throws Throwable {
    String path = request.getRequestURI();
    if (path.endsWith("/auth/login")) return call.proceed();
    var user = me();
    String[] parts = path.substring("/api/v1/".length()).split("/");
    int offset = parts[0].equals("orders") || parts[0].equals("master") || parts[0].equals("recycle") ? 1 : 0;
    String action = parts.length > offset + 2 ? parts[offset + 2] : call.getSignature().getName();
    String module = parts[offset];
    String key = request.getHeader("Idempotency-Key");
    List<?> refs = Collections.singletonList(null);
    boolean success = false;
    try {
      if (key != null) {
        Rule.check(key.matches("[a-zA-Z0-9_-]{8,100}"), "请求标识不正确");
        if (!cache.claim("request:" + user.id() + ":" + key)) throw new Rule(409, "请求已提交，请刷新后查看");
      }
      Result result = (Result) call.proceed();
      success = true;
      refs = result.data() instanceof List<?> items ? items : Collections.singletonList(result.data());
      cache.invalidate("data");
      return result;
    } finally {
      for (Object ref : refs)
        db.run(
          "insert into sys_operation_log(username,module,action,reference_no,success) values(?,?,?,?,?)",
          user.username(),
          module.substring(0, Math.min(64, module.length())),
          action.substring(0, Math.min(120, action.length())),
          ref == null ? null : String.valueOf(ref),
          success
        );
    }
  }
}
