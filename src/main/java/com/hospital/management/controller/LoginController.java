package com.hospital.management.controller;

import com.hospital.management.dto.LoginUser;
import com.hospital.management.service.SysUserService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * 登录、注册与退出登录。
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

    /**
     * 注册页。已登录用户直接回到首页。
     */
    @GetMapping("/register")
    public String registerPage(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session != null && session.getAttribute(LoginUser.SESSION_KEY) != null) {
            return "redirect:/";
        }
        return "register";
    }

    /**
     * 处理注册。失败时回填表单内容并展示原因，成功则跳转登录页。
     */
    @PostMapping("/register")
    public String register(@RequestParam(name = "username", required = false) String username,
                          @RequestParam(name = "password", required = false) String password,
                          @RequestParam(name = "confirmPassword", required = false) String confirmPassword,
                          @RequestParam(name = "role", required = false) String role,
                          @RequestParam(name = "businessId", required = false) String businessId,
                          HttpServletRequest request,
                          Model model) {
        // 已登录用户不允许再通过注册页创建账号，与 GET /register 行为保持一致
        HttpSession session = request.getSession(false);
        if (session != null && session.getAttribute(LoginUser.SESSION_KEY) != null) {
            return "redirect:/";
        }

        SysUserService.RegisterResult result =
                sysUserService.register(username, password, confirmPassword, role, businessId);

        if (!result.success()) {
            model.addAttribute("error", result.message());
            model.addAttribute("username", username);
            model.addAttribute("role", role);
            model.addAttribute("businessId", businessId);
            return "register";
        }
        return "redirect:/login?registered";
    }
}
