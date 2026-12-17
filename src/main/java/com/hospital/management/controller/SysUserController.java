package com.hospital.management.controller;

import com.hospital.management.service.SysUserService;
import com.hospital.management.util.SessionUtils;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * 账号审核：自助注册的医生/护士/病人账号需管理员审核后才能登录。
 * /users/** 仅 ADMIN 可访问，权限由 RoleInterceptor 强制，前端隐藏按钮不作为安全手段。
 */
@Controller
@RequestMapping("/users")
public class SysUserController {

    private static final String ACTIVE_MENU = "users";

    private final SysUserService sysUserService;

    public SysUserController(SysUserService sysUserService) {
        this.sysUserService = sysUserService;
    }

    /**
     * 待审核账号列表。
     */
    @GetMapping("/pending")
    public String pending(Model model) {
        model.addAttribute("accounts", sysUserService.listPending());
        model.addAttribute("activeMenu", ACTIVE_MENU);
        return "user/pending";
    }

    /**
     * 审核通过。
     */
    @PostMapping("/{id}/approve")
    public String approve(@PathVariable("id") Long id, HttpServletRequest request,
                          RedirectAttributes redirectAttributes) {
        Long operatorId = SessionUtils.requireLoginUser(request).getUserId();
        flash(redirectAttributes, sysUserService.approve(id, operatorId));
        return "redirect:/users/pending";
    }

    /**
     * 拒绝申请：删除待审核账号并释放业务编号。
     */
    @PostMapping("/{id}/reject")
    public String reject(@PathVariable("id") Long id, HttpServletRequest request,
                         RedirectAttributes redirectAttributes) {
        Long operatorId = SessionUtils.requireLoginUser(request).getUserId();
        flash(redirectAttributes, sysUserService.reject(id, operatorId));
        return "redirect:/users/pending";
    }

    private void flash(RedirectAttributes redirectAttributes, SysUserService.ReviewResult result) {
        if (result.success()) {
            redirectAttributes.addFlashAttribute("success", result.message());
        } else {
            redirectAttributes.addFlashAttribute("error", result.message());
        }
    }
}
