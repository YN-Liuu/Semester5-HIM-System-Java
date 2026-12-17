package com.hospital.management.controller;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.hospital.management.entity.Nurse;
import com.hospital.management.entity.OperatingRoom;
import com.hospital.management.entity.Surgery;
import com.hospital.management.service.NurseService;
import com.hospital.management.service.OperatingRoomService;
import com.hospital.management.service.SurgeryService;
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
import java.util.List;

/**
 * 手术室管理。
 * 只读路径 /operating-rooms/**：ADMIN、DOCTOR、NURSE；
 * 写操作路径 /operating-rooms/manage/**：仅 ADMIN，后端由 RoleInterceptor 强制。
 */
@Controller
@RequestMapping("/operating-rooms")
public class OperatingRoomController {

    private static final int ROOM_NO_MAX_LENGTH = 20;

    private static final int TYPE_MAX_LENGTH = 30;

    private static final String ACTIVE_MENU = "operating-rooms";

    private final OperatingRoomService operatingRoomService;

    private final NurseService nurseService;

    private final SurgeryService surgeryService;

    public OperatingRoomController(OperatingRoomService operatingRoomService,
                                   NurseService nurseService,
                                   SurgeryService surgeryService) {
        this.operatingRoomService = operatingRoomService;
        this.nurseService = nurseService;
        this.surgeryService = surgeryService;
    }

    /**
     * 手术室列表。
     */
    @GetMapping
    public String list(Model model, HttpServletRequest request) {
        model.addAttribute("rooms", operatingRoomService.list(
                Wrappers.<OperatingRoom>lambdaQuery().orderByAsc(OperatingRoom::getRoomNo)));
        model.addAttribute("canManage",
                SessionUtils.ROLE_ADMIN.equals(SessionUtils.requireLoginUser(request).getRole()));
        model.addAttribute("activeMenu", ACTIVE_MENU);
        return "operating-room/list";
    }

    /**
     * 新增表单。
     */
    @GetMapping("/manage/new")
    public String createForm(Model model) {
        OperatingRoom room = new OperatingRoom();
        model.addAttribute("room", room);
        model.addAttribute("roomMode", "create");
        model.addAttribute("activeMenu", ACTIVE_MENU);
        return "operating-room/form";
    }

    /**
     * 保存新增。
     */
    @PostMapping("/manage/save")
    public String save(@RequestParam(name = "roomNo", required = false) String roomNo,
                       @RequestParam(name = "type", required = false) String type,
                       RedirectAttributes redirectAttributes) {
        String normalizedNo = roomNo == null ? "" : roomNo.trim();
        String normalizedType = normalizeType(type);

        if (normalizedNo.isEmpty()) {
            return failToNew(redirectAttributes, "手术室编号不能为空");
        }
        if (normalizedNo.length() > ROOM_NO_MAX_LENGTH) {
            return failToNew(redirectAttributes, "手术室编号长度不能超过 " + ROOM_NO_MAX_LENGTH + " 个字符");
        }
        if (normalizedType != null && normalizedType.length() > TYPE_MAX_LENGTH) {
            return failToNew(redirectAttributes, "手术室类型长度不能超过 " + TYPE_MAX_LENGTH + " 个字符");
        }
        if (operatingRoomService.getById(normalizedNo) != null) {
            return failToNew(redirectAttributes, "手术室编号 " + normalizedNo + " 已存在，请更换编号");
        }

        OperatingRoom room = new OperatingRoom();
        room.setRoomNo(normalizedNo);
        room.setType(normalizedType);
        try {
            operatingRoomService.save(room);
        } catch (DuplicateKeyException ex) {
            return failToNew(redirectAttributes, "手术室编号 " + normalizedNo + " 已存在，请更换编号");
        } catch (DataIntegrityViolationException ex) {
            return failToNew(redirectAttributes, "手术室数据不合法，请检查后重试");
        }

        redirectAttributes.addFlashAttribute("success", "手术室 " + normalizedNo + " 新增成功");
        return "redirect:/operating-rooms";
    }

    /**
     * 编辑表单。
     */
    @GetMapping("/manage/edit/{roomNo}")
    public String editForm(@PathVariable("roomNo") String roomNo,
                           Model model, RedirectAttributes redirectAttributes) {
        OperatingRoom room = operatingRoomService.getById(roomNo);
        if (room == null) {
            redirectAttributes.addFlashAttribute("error", "手术室 " + roomNo + " 不存在或已被删除");
            return "redirect:/operating-rooms";
        }
        model.addAttribute("room", room);
        model.addAttribute("roomMode", "edit");
        model.addAttribute("activeMenu", ACTIVE_MENU);
        return "operating-room/form";
    }

    /**
     * 保存编辑：只允许修改类型，主键不可变更。
     */
    @PostMapping("/manage/edit")
    public String update(@RequestParam(name = "roomNo", required = false) String roomNo,
                         @RequestParam(name = "type", required = false) String type,
                         RedirectAttributes redirectAttributes) {
        String normalizedNo = roomNo == null ? "" : roomNo.trim();
        if (normalizedNo.isEmpty()) {
            redirectAttributes.addFlashAttribute("error", "手术室编号不能为空");
            return "redirect:/operating-rooms";
        }
        if (operatingRoomService.getById(normalizedNo) == null) {
            redirectAttributes.addFlashAttribute("error", "手术室 " + normalizedNo + " 不存在或已被删除");
            return "redirect:/operating-rooms";
        }

        String normalizedType = normalizeType(type);
        if (normalizedType != null && normalizedType.length() > TYPE_MAX_LENGTH) {
            redirectAttributes.addFlashAttribute("error", "手术室类型长度不能超过 " + TYPE_MAX_LENGTH + " 个字符");
            return "redirect:/operating-rooms/manage/edit/" + normalizedNo;
        }

        // 使用 UpdateWrapper 显式 set，保证清空类型时能把值置为 NULL
        operatingRoomService.update(Wrappers.<OperatingRoom>lambdaUpdate()
                .eq(OperatingRoom::getRoomNo, normalizedNo)
                .set(OperatingRoom::getType, normalizedType));

        redirectAttributes.addFlashAttribute("success", "手术室 " + normalizedNo + " 修改成功");
        return "redirect:/operating-rooms";
    }

    /**
     * 删除手术室。被护士固定归属或手术记录引用时，给出准确的阻止原因。
     */
    @PostMapping("/manage/delete/{roomNo}")
    public String delete(@PathVariable("roomNo") String roomNo, RedirectAttributes redirectAttributes) {
        if (operatingRoomService.getById(roomNo) == null) {
            redirectAttributes.addFlashAttribute("error", "手术室 " + roomNo + " 不存在或已被删除");
            return "redirect:/operating-rooms";
        }

        long nurseCount = nurseService.count(
                Wrappers.<Nurse>lambdaQuery().eq(Nurse::getRoomNo, roomNo));
        long surgeryCount = surgeryService.count(
                Wrappers.<Surgery>lambdaQuery().eq(Surgery::getRoomNo, roomNo));
        if (nurseCount > 0 || surgeryCount > 0) {
            List<String> reasons = new ArrayList<>();
            if (nurseCount > 0) {
                reasons.add("正在被护士记录使用（" + nurseCount + " 名护士固定归属该手术室）");
            }
            if (surgeryCount > 0) {
                reasons.add("正在被手术记录使用（" + surgeryCount + " 台手术安排在该手术室）");
            }
            redirectAttributes.addFlashAttribute("error",
                    "手术室 " + roomNo + " 无法删除：" + String.join("；", reasons) + "。");
            return "redirect:/operating-rooms";
        }

        try {
            operatingRoomService.removeById(roomNo);
        } catch (DataIntegrityViolationException ex) {
            redirectAttributes.addFlashAttribute("error",
                    "手术室 " + roomNo + " 仍被其他业务数据引用，无法删除");
            return "redirect:/operating-rooms";
        }
        redirectAttributes.addFlashAttribute("success", "手术室 " + roomNo + " 已删除");
        return "redirect:/operating-rooms";
    }

    private String failToNew(RedirectAttributes redirectAttributes, String message) {
        redirectAttributes.addFlashAttribute("error", message);
        return "redirect:/operating-rooms/manage/new";
    }

    private String normalizeType(String type) {
        if (type == null) {
            return null;
        }
        String trimmed = type.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
