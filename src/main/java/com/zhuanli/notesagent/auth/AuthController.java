package com.zhuanli.notesagent.auth;

import com.zhuanli.notesagent.common.ApiException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final UserRepository userRepository;
    private final JwtService jwtService;
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();

    public AuthController(UserRepository userRepository, JwtService jwtService) {
        this.userRepository = userRepository;
        this.jwtService = jwtService;
    }

    public record AuthRequest(
            @NotBlank(message = "不能为空") @Size(min = 3, max = 32, message = "长度需在 3-32 之间") String username,
            @NotBlank(message = "不能为空") @Size(min = 6, max = 64, message = "长度需在 6-64 之间") String password) {
    }

    @PostMapping("/register")
    public Map<String, Object> register(@Valid @RequestBody AuthRequest req) {
        if (userRepository.existsByUsername(req.username())) {
            throw new ApiException(409, "用户名已存在");
        }
        User user = userRepository.save(new User(req.username(), encoder.encode(req.password())));
        return Map.of("code", 0, "userId", user.getId(), "token", jwtService.issue(user.getId(), user.getUsername()));
    }

    @PostMapping("/login")
    public Map<String, Object> login(@Valid @RequestBody AuthRequest req) {
        User user = userRepository.findByUsername(req.username())
                .orElseThrow(() -> new ApiException(401, "用户名或密码错误"));
        if (!encoder.matches(req.password(), user.getPasswordHash())) {
            throw new ApiException(401, "用户名或密码错误");
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("code", 0);
        body.put("userId", user.getId());
        body.put("token", jwtService.issue(user.getId(), user.getUsername()));
        return body;
    }
}
