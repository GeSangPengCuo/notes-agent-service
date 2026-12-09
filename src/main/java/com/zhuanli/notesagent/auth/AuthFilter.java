package com.zhuanli.notesagent.auth;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

/**
 * 轻量鉴权：解析 Bearer token，把 userId 放进 request attribute。
 * 需要鉴权的路径以 /api/notes、/api/agent 开头，其余放行。
 */
@Component
public class AuthFilter extends OncePerRequestFilter {

    public static final String USER_ID_ATTR = "userId";

    private static final List<String> PROTECTED_PREFIXES = List.of("/api/notes", "/api/agent");

    private final JwtService jwtService;

    public AuthFilter(JwtService jwtService) {
        this.jwtService = jwtService;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {

        String path = request.getRequestURI();
        boolean needAuth = PROTECTED_PREFIXES.stream().anyMatch(path::startsWith);
        if (!needAuth) {
            chain.doFilter(request, response);
            return;
        }

        String header = request.getHeader("Authorization");
        if (header == null || !header.startsWith("Bearer ")) {
            write401(response, "缺少 Authorization: Bearer <token>");
            return;
        }

        try {
            Long userId = jwtService.parseUserId(header.substring(7).trim());
            request.setAttribute(USER_ID_ATTR, userId);
        } catch (Exception e) {
            write401(response, "token 无效或已过期");
            return;
        }

        chain.doFilter(request, response);
    }

    private void write401(HttpServletResponse response, String message) throws IOException {
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write("{\"code\":401,\"message\":\"" + message + "\"}");
    }
}
