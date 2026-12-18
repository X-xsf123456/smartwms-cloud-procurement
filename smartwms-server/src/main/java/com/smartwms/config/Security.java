package com.smartwms.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartwms.common.*;
import com.smartwms.security.Auth;
import com.smartwms.shop.StoreAccounts;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import org.springframework.context.annotation.*;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.*;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.filter.OncePerRequestFilter;

@Configuration
public class Security {

  @Bean
  SecurityFilterChain chain(
    HttpSecurity http,
    Auth auth,
    StoreAccounts store,
    ObjectMapper json
  ) throws Exception {
    return http
      .csrf(c -> c.disable())
      .sessionManagement(c -> c.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
      .authorizeHttpRequests(c ->
        c
          .requestMatchers(
            "/api/v1/auth/login",
            "/api/v1/store/login",
            "/api/v1/store/register",
            "/api/v1/store/code",
            "/api/v1/store/code-login",
            "/api/v1/store/reset-password",
            "/api/v1/store/catalog",
            "/v3/api-docs/**",
            "/swagger-ui/**",
            "/swagger-ui.html",
            "/error"
          )
          .permitAll()
          .requestMatchers("/api/v1/store/**")
          .hasAuthority("BUYER")
          .anyRequest()
          .hasAuthority("STAFF")
      )
      .exceptionHandling(c ->
        c
          .accessDeniedHandler((req, res, e) -> {
            res.setStatus(403);
            res.setContentType("application/json;charset=UTF-8");
            json.writeValue(res.getWriter(), Result.error(403, "当前账号没有该接口权限"));
          })
          .authenticationEntryPoint((req, res, e) -> {
            res.setStatus(401);
            res.setContentType("application/json;charset=UTF-8");
            json.writeValue(res.getWriter(), Result.error(401, "请重新登录"));
          })
      )
      .addFilterBefore(
        new OncePerRequestFilter() {
          @Override
          protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws IOException, ServletException
          {
            var h = req.getHeader("Authorization");
            if (h != null && h.startsWith("Bearer ")) try {
              boolean buyer = h.startsWith("Bearer shop_");
              Object actor = buyer
                ? store.authenticate(h.substring(7), req)
                : auth.authenticate(h.substring(7), req);
              if (actor != null) SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(
                  actor,
                  null,
                  java.util.List.of(new SimpleGrantedAuthority(buyer ? "BUYER" : "STAFF"))
                )
              );
            } catch (io.jsonwebtoken.JwtException | IllegalArgumentException | Rule ignored) {}
            chain.doFilter(req, res);
          }
        },
        UsernamePasswordAuthenticationFilter.class
      )
      .build();
  }
}
