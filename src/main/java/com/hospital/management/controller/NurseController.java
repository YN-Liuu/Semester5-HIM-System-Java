package com.hospital.management.controller;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.hospital.management.entity.Assistance;
import com.hospital.management.entity.Bed;
import com.hospital.management.entity.Nurse;
import com.hospital.management.entity.OperatingRoom;
import com.hospital.management.entity.SysUser;
import com.hospital.management.service.AssistanceService;
import com.hospital.management.service.BedService;
import com.hospital.management.service.NurseService;
import com.hospital.management.service.OperatingRoomService;
import com.hospital.management.service.SysUserService;
import com.hospital.management.util.SessionUtils;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 护士管理。
 * 只读路径 /nurses/**：ADMIN、DOCTOR、NURSE；
 * 写操作路径 /nurses/manage/**：仅 ADMIN，后端由 RoleInterceptor 强制。
 */
@Controller
@RequestMapping("/nurses")
public class NurseController {

    private static final int NURSE_NO_MAX_LENGTH = 20;

    private static final int NAME_MAX_LENGTH = 50;

    private static final int TITLE_MAX_LENGTH = 30;

    private static final String ACTIVE_MENU = "nurses";

    private final NurseService nurseService;

    private final OperatingRoomService operatingRoomService;

    private final BedService bedService;

    private final SysUserService sysUserService;

    private final AssistanceService assistanceService;

    public NurseController(NurseService nurseService,
                           OperatingRoomService operatingRoomService,
                           BedService bedService,
                           SysUserService sysUserService,
                           AssistanceService assistanceService) {
        this.nurseService = nurseService;
        this.operatingRoomService = operatingRoomService;
        this.bedService = bedService;
        this.sysUserService = sysUserService;
        this.assistanceService = assistanceService;
    }

    /**
     * 护士列表。
     */
    @GetMapping
    public String list(Model model, HttpServletRequest request) {
        model.addAttribute("nurses", nurseService.list(
                Wrappers.<Nurse>lambdaQuery().orderByAsc(Nurse::getNurseNo)));
        model.addAttribute("roomTypes", loadRoomTypes());
        model.addAttribute("canManage",
                SessionUtils.ROLE_ADMIN.equals(SessionUtils.requireLoginUser(request).getRole()));
        model.addAttribute("activeMenu", ACTIVE_MENU);
        return "nurse/list";
    }

    /**
     * 新增表单。
     */
    @GetMapping("/manage/new")
    public String createForm(Model model) {
        Nurse nurse = new Nurse();
        model.addAttribute("nurse", nurse);
        model.addAttribute("nurseMode", "create");
        addFormOptions(model);
        return "nurse/form";
    }

    /**
     * 保存新增。
     */
    @PostMapping("/manage/save")
    public String save(@RequestParam(name = "nurseNo", required = false) String nurseNo,
                       @RequestParam(name = "name", required = false) String name,
                       @RequestParam(name = "title", required = false) String title,
                       @RequestParam(name = "roomNo", required = false) String roomNo,
                       RedirectAttributes redirectAttributes) {
        String normalizedNo = trimToEmpty(nurseNo);
        String normalizedName = trimToEmpty(name);
        String normalizedTitle = trimToEmpty(title);
        String normalizedRoomNo = trimToNull(roomNo);

        String error = validate(normalizedNo, normalizedName, normalizedTitle, normalizedRoomNo);
        if (error != null) {
            return failToNew(redirectAttributes, error);
        }
        if (nurseService.getById(normalizedNo) != null) {
            return failToNew(redirectAttributes, "护士工号 " + normalizedNo + " 已存在，请更换工号");
        }

        Nurse nurse = new Nurse();
        nurse.setNurseNo(normalizedNo);
        nurse.setName(normalizedName);
        nurse.setTitle(normalizedTitle);
        nurse.setRoomNo(normalizedRoomNo);
        try {
            nurseService.save(nurse);
        } catch (DuplicateKeyException ex) {
            return failToNew(redirectAttributes, "护士工号 " + normalizedNo + " 已存在，请更换工号");
        } catch (DataIntegrityViolationException ex) {
            return failToNew(redirectAttributes, "护士信息保存失败，请检查填写内容后重试");
        }

        redirectAttributes.addFlashAttribute("success",
                "护士信息新增成功。如需登录，请在账号管理中绑定账号。");
        return "redirect:/nurses";
    }

    /**
     * 编辑表单。
     */
    @GetMapping("/manage/edit/{nurseNo}")
    public String editForm(@PathVariable("nurseNo") String nurseNo,
                           Model model, RedirectAttributes redirectAttributes) {
        Nurse nurse = nurseService.getById(nurseNo);
        if (nurse == null) {
            redirectAttributes.addFlashAttribute("error", "护士 " + nurseNo + " 不存在或已被删除");
            return "redirect:/nurses";
        }
        model.addAttribute("nurse", nurse);
        model.addAttribute("nurseMode", "edit");
        addFormOptions(model);
        return "nurse/form";
    }

    /**
     * 保存编辑：工号不可修改，可修改姓名、职称与固定手术室。
     */
    @PostMapping("/manage/edit")
    public String update(@RequestParam(name = "nurseNo", required = false) String nurseNo,
                         @RequestParam(name = "name", required = false) String name,
                         @RequestParam(name = "title", required = false) String title,
                         @RequestParam(name = "roomNo", required = false) String roomNo,
                         RedirectAttributes redirectAttributes) {
        String normalizedNo = trimToEmpty(nurseNo);
        if (normalizedNo.isEmpty()) {
            redirectAttributes.addFlashAttribute("error", "护士工号不能为空");
            return "redirect:/nurses";
        }
        if (nurseService.getById(normalizedNo) == null) {
            redirectAttributes.addFlashAttribute("error", "护士 " + normalizedNo + " 不存在或已被删除");
            return "redirect:/nurses";
        }

        String normalizedName = trimToEmpty(name);
        String normalizedTitle = trimToEmpty(title);
        String normalizedRoomNo = trimToNull(roomNo);

        String error = validate(null, normalizedName, normalizedTitle, normalizedRoomNo);
        if (error != null) {
            redirectAttributes.addFlashAttribute("error", error);
            return "redirect:/nurses/manage/edit/" + normalizedNo;
        }

        // 显式 set，保证清空手术室时写入 SQL NULL，而不是被 updateById 忽略
        nurseService.update(Wrappers.<Nurse>lambdaUpdate()
                .eq(Nurse::getNurseNo, normalizedNo)
                .set(Nurse::getName, normalizedName)
                .set(Nurse::getTitle, normalizedTitle)
                .set(Nurse::getRoomNo, normalizedRoomNo));

        redirectAttributes.addFlashAttribute("success", "护士信息修改成功");
        return "redirect:/nurses";
    }

    /**
     * 删除护士：先统计关联，全部为 0 才尝试删除。
     */
    @PostMapping("/manage/delete/{nurseNo}")
    public String delete(@PathVariable("nurseNo") String nurseNo, RedirectAttributes redirectAttributes) {
        if (nurseService.getById(nurseNo) == null) {
            redirectAttributes.addFlashAttribute("error", "护士 " + nurseNo + " 不存在或已被删除");
            return "redirect:/nurses";
        }

        long bedCount = bedService.count(Wrappers.<Bed>lambdaQuery().eq(Bed::getNurseNo, nurseNo));
        long accountCount = sysUserService.count(Wrappers.<SysUser>lambdaQuery().eq(SysUser::getNurseNo, nurseNo));
        long assistanceCount = assistanceService.count(
                Wrappers.<Assistance>lambdaQuery().eq(Assistance::getNurseNo, nurseNo));

        List<String> reasons = new ArrayList<>();
        if (bedCount > 0) {
            reasons.add("该护士仍负责 " + bedCount + " 张病床");
        }
        if (accountCount > 0) {
            reasons.add("该护士仍绑定 " + accountCount + " 个登录账号");
        }
        if (assistanceCount > 0) {
            reasons.add("该护士仍有 " + assistanceCount + " 条手术协助记录");
        }
        if (!reasons.isEmpty()) {
            redirectAttributes.addFlashAttribute("error",
                    "护士 " + nurseNo + " 无法删除：" + String.join("；", reasons) + "。");
            return "redirect:/nurses";
        }

        try {
            nurseService.removeById(nurseNo);
        } catch (DataIntegrityViolationException ex) {
            redirectAttributes.addFlashAttribute("error",
                    "护士 " + nurseNo + " 无法删除：仍存在关联数据（病床、登录账号或手术协助记录）");
            return "redirect:/nurses";
        }

        redirectAttributes.addFlashAttribute("success", "护士 " + nurseNo + " 已删除");
        return "redirect:/nurses";
    }

    /**
     * 手术室编号到类型的映射，一次查询构建，避免逐行查库。
     */
    private Map<String, String> loadRoomTypes() {
        Map<String, String> roomTypes = new HashMap<>();
        for (OperatingRoom room : operatingRoomService.list()) {
            roomTypes.put(room.getRoomNo(), room.getType());
        }
        return roomTypes;
    }

    private void addFormOptions(Model model) {
        model.addAttribute("rooms", operatingRoomService.list(
                Wrappers.<OperatingRoom>lambdaQuery().orderByAsc(OperatingRoom::getRoomNo)));
        model.addAttribute("activeMenu", ACTIVE_MENU);
    }

    /**
     * 通用校验：护士工号仅在新增时校验。
     */
    private String validate(String nurseNo, String name, String title, String roomNo) {
        if (nurseNo != null) {
            if (nurseNo.isEmpty()) {
                return "护士工号不能为空";
            }
            if (nurseNo.length() > NURSE_NO_MAX_LENGTH) {
                return "护士工号长度不能超过 " + NURSE_NO_MAX_LENGTH + " 个字符";
            }
        }
        if (name.isEmpty()) {
            return "姓名不能为空";
        }
        if (name.length() > NAME_MAX_LENGTH) {
            return "姓名长度不能超过 " + NAME_MAX_LENGTH + " 个字符";
        }
        if (title.isEmpty()) {
            return "职称不能为空";
        }
        if (title.length() > TITLE_MAX_LENGTH) {
            return "职称长度不能超过 " + TITLE_MAX_LENGTH + " 个字符";
        }
        if (roomNo != null && operatingRoomService.getById(roomNo) == null) {
            return "固定手术室 " + roomNo + " 不存在，请重新选择";
        }
        return null;
    }

    private String failToNew(RedirectAttributes redirectAttributes, String message) {
        redirectAttributes.addFlashAttribute("error", message);
        return "redirect:/nurses/manage/new";
    }

    private String trimToEmpty(String value) {
        return value == null ? "" : value.trim();
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
