package com.hospital.management.controller;

import com.hospital.management.dto.LoginUser;
import com.hospital.management.service.SysUserService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * 登录与退出登录。
 */
@Controller
public class LoginController {

    private final SysUserService sysUserService;

    public LoginController(SysUserService sysUserService) {
        this.sysUserService = sysUserService;
    }

    /**
     * 登录页。已登录用户直接回到首页。
     */
    @GetMapping("/login")
    public String loginPage(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session != null && session.getAttribute(LoginUser.SESSION_KEY) != null) {
            return "redirect:/";
        }
        return "login";
    }

    /**
     * 处理登录，成功后重定向首页。
     */
    @PostMapping("/login")
    public String login(@RequestParam(name = "username", required = false) String username,
                        @RequestParam(name = "password", required = false) String password,
                        HttpServletRequest request) {
        SysUserService.AuthResult result = sysUserService.authenticate(username, password);

        if (result.status() == SysUserService.AuthStatus.DISABLED) {
            return "redirect:/login?disabled";
        }
        if (result.status() != SysUserService.AuthStatus.SUCCESS) {
            return "redirect:/login?error";
        }

        HttpSession session = request.getSession(true);
        // 更换会话 ID，防止会话固定攻击
        request.changeSessionId();
        session.setAttribute(LoginUser.SESSION_KEY, result.loginUser());
        return "redirect:/";
    }

    /**
     * 退出登录：作废整个会话。
     */
    @PostMapping("/logout")
    public String logout(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session != null) {
            session.invalidate();
        }
        return "redirect:/login?logout";
    }
}
