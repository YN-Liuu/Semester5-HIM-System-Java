package com.hospital.management.controller;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.hospital.management.entity.Assistance;
import com.hospital.management.entity.Diagnosis;
import com.hospital.management.entity.Doctor;
import com.hospital.management.entity.Prescription;
import com.hospital.management.entity.Surgery;
import com.hospital.management.entity.SysUser;
import com.hospital.management.service.AssistanceService;
import com.hospital.management.service.DiagnosisService;
import com.hospital.management.service.DoctorService;
import com.hospital.management.service.PrescriptionService;
import com.hospital.management.service.SurgeryService;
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
import java.util.List;

/**
 * 医生管理。
 * 只读路径 /doctors/**：ADMIN、DOCTOR、NURSE；
 * 写操作路径 /doctors/manage/**：仅 ADMIN，后端由 RoleInterceptor 强制。
 */
@Controller
@RequestMapping("/doctors")
public class DoctorController {

    private static final int DOCTOR_NO_MAX_LENGTH = 20;

    private static final int NAME_MAX_LENGTH = 50;

    private static final int TITLE_MAX_LENGTH = 30;

    private static final String ACTIVE_MENU = "doctors";

    private final DoctorService doctorService;

    private final SurgeryService surgeryService;

    private final DiagnosisService diagnosisService;

    private final PrescriptionService prescriptionService;

    private final AssistanceService assistanceService;

    private final SysUserService sysUserService;

    public DoctorController(DoctorService doctorService,
                            SurgeryService surgeryService,
                            DiagnosisService diagnosisService,
                            PrescriptionService prescriptionService,
                            AssistanceService assistanceService,
                            SysUserService sysUserService) {
        this.doctorService = doctorService;
        this.surgeryService = surgeryService;
        this.diagnosisService = diagnosisService;
        this.prescriptionService = prescriptionService;
        this.assistanceService = assistanceService;
        this.sysUserService = sysUserService;
    }

    /**
     * 医生列表。
     */
    @GetMapping
    public String list(Model model, HttpServletRequest request) {
        model.addAttribute("doctors", doctorService.list(
                Wrappers.<Doctor>lambdaQuery().orderByAsc(Doctor::getDoctorNo)));
        model.addAttribute("canManage",
                SessionUtils.ROLE_ADMIN.equals(SessionUtils.requireLoginUser(request).getRole()));
        model.addAttribute("activeMenu", ACTIVE_MENU);
        return "doctor/list";
    }

    /**
     * 新增表单。
     */
    @GetMapping("/manage/new")
    public String createForm(Model model) {
        Doctor doctor = new Doctor();
        model.addAttribute("doctor", doctor);
        model.addAttribute("doctorMode", "create");
        model.addAttribute("activeMenu", ACTIVE_MENU);
        return "doctor/form";
    }

    /**
     * 保存新增。
     */
    @PostMapping("/manage/save")
    public String save(@RequestParam(name = "doctorNo", required = false) String doctorNo,
                       @RequestParam(name = "name", required = false) String name,
                       @RequestParam(name = "title", required = false) String title,
                       RedirectAttributes redirectAttributes) {
        String normalizedNo = trimToEmpty(doctorNo);
        String normalizedName = trimToEmpty(name);
        String normalizedTitle = trimToEmpty(title);

        String error = validate(normalizedNo, normalizedName, normalizedTitle, true);
        if (error != null) {
            return failToNew(redirectAttributes, error);
        }
        if (doctorService.getById(normalizedNo) != null) {
            return failToNew(redirectAttributes, "医生工号 " + normalizedNo + " 已存在，请更换工号");
        }

        Doctor doctor = new Doctor();
        doctor.setDoctorNo(normalizedNo);
        doctor.setName(normalizedName);
        doctor.setTitle(normalizedTitle);
        try {
            doctorService.save(doctor);
        } catch (DuplicateKeyException ex) {
            return failToNew(redirectAttributes, "医生工号 " + normalizedNo + " 已存在，请更换工号");
        } catch (DataIntegrityViolationException ex) {
            return failToNew(redirectAttributes, "医生信息保存失败，请检查填写内容后重试");
        }

        redirectAttributes.addFlashAttribute("success",
                "医生信息新增成功。如需登录，请在账号管理中绑定账号。");
        return "redirect:/doctors";
    }

    /**
     * 编辑表单。
     */
    @GetMapping("/manage/edit/{doctorNo}")
    public String editForm(@PathVariable("doctorNo") String doctorNo,
                           Model model, RedirectAttributes redirectAttributes) {
        Doctor doctor = doctorService.getById(doctorNo);
        if (doctor == null) {
            redirectAttributes.addFlashAttribute("error", "医生 " + doctorNo + " 不存在或已被删除");
            return "redirect:/doctors";
        }
        model.addAttribute("doctor", doctor);
        model.addAttribute("doctorMode", "edit");
        model.addAttribute("activeMenu", ACTIVE_MENU);
        return "doctor/form";
    }

    /**
     * 保存编辑：工号不可修改，仅更新姓名与职称，时间戳交由数据库维护。
     */
    @PostMapping("/manage/edit")
    public String update(@RequestParam(name = "doctorNo", required = false) String doctorNo,
                         @RequestParam(name = "name", required = false) String name,
                         @RequestParam(name = "title", required = false) String title,
                         RedirectAttributes redirectAttributes) {
        String normalizedNo = trimToEmpty(doctorNo);
        if (normalizedNo.isEmpty()) {
            redirectAttributes.addFlashAttribute("error", "医生工号不能为空");
            return "redirect:/doctors";
        }
        if (doctorService.getById(normalizedNo) == null) {
            redirectAttributes.addFlashAttribute("error", "医生 " + normalizedNo + " 不存在或已被删除");
            return "redirect:/doctors";
        }

        String normalizedName = trimToEmpty(name);
        String normalizedTitle = trimToEmpty(title);
        String error = validate(null, normalizedName, normalizedTitle, false);
        if (error != null) {
            redirectAttributes.addFlashAttribute("error", error);
            return "redirect:/doctors/manage/edit/" + normalizedNo;
        }

        // 只更新允许修改的字段，不回写 created_at / updated_at，保证 ON UPDATE 生效
        doctorService.update(Wrappers.<Doctor>lambdaUpdate()
                .eq(Doctor::getDoctorNo, normalizedNo)
                .set(Doctor::getName, normalizedName)
                .set(Doctor::getTitle, normalizedTitle));

        redirectAttributes.addFlashAttribute("success", "医生信息修改成功");
        return "redirect:/doctors";
    }

    /**
     * 删除医生：五类关联全部为 0 才允许删除。
     */
    @PostMapping("/manage/delete/{doctorNo}")
    public String delete(@PathVariable("doctorNo") String doctorNo, RedirectAttributes redirectAttributes) {
        if (doctorService.getById(doctorNo) == null) {
            redirectAttributes.addFlashAttribute("error", "医生 " + doctorNo + " 不存在或已被删除");
            return "redirect:/doctors";
        }

        long surgeryCount = surgeryService.count(
                Wrappers.<Surgery>lambdaQuery().eq(Surgery::getDoctorNo, doctorNo));
        long diagnosisCount = diagnosisService.count(
                Wrappers.<Diagnosis>lambdaQuery().eq(Diagnosis::getDoctorNo, doctorNo));
        long prescriptionCount = prescriptionService.count(
                Wrappers.<Prescription>lambdaQuery().eq(Prescription::getDoctorNo, doctorNo));
        long assistanceCount = assistanceService.count(
                Wrappers.<Assistance>lambdaQuery().eq(Assistance::getDoctorNo, doctorNo));
        long accountCount = sysUserService.count(
                Wrappers.<SysUser>lambdaQuery().eq(SysUser::getDoctorNo, doctorNo));

        List<String> reasons = new ArrayList<>();
        if (surgeryCount > 0) {
            reasons.add("该医生仍有 " + surgeryCount + " 台主刀手术");
        }
        if (diagnosisCount > 0) {
            reasons.add("该医生仍出具 " + diagnosisCount + " 份诊断书");
        }
        if (prescriptionCount > 0) {
            reasons.add("该医生仍开具 " + prescriptionCount + " 张处方");
        }
        if (assistanceCount > 0) {
            reasons.add("该医生仍有 " + assistanceCount + " 条手术协助记录");
        }
        if (accountCount > 0) {
            reasons.add("该医生仍绑定 " + accountCount + " 个登录账号");
        }
        if (!reasons.isEmpty()) {
            redirectAttributes.addFlashAttribute("error",
                    "医生 " + doctorNo + " 无法删除：" + String.join("；", reasons) + "。");
            return "redirect:/doctors";
        }

        try {
            doctorService.removeById(doctorNo);
        } catch (DataIntegrityViolationException ex) {
            redirectAttributes.addFlashAttribute("error",
                    "医生 " + doctorNo + " 无法删除：仍存在关联数据（手术、诊断、处方、协助记录或登录账号）");
            return "redirect:/doctors";
        }

        redirectAttributes.addFlashAttribute("success", "医生 " + doctorNo + " 已删除");
        return "redirect:/doctors";
    }

    private String validate(String doctorNo, String name, String title, boolean checkNo) {
        if (checkNo) {
            if (doctorNo.isEmpty()) {
                return "医生工号不能为空";
            }
            if (doctorNo.length() > DOCTOR_NO_MAX_LENGTH) {
                return "医生工号长度不能超过 " + DOCTOR_NO_MAX_LENGTH + " 个字符";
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
        return null;
    }

    private String failToNew(RedirectAttributes redirectAttributes, String message) {
        redirectAttributes.addFlashAttribute("error", message);
        return "redirect:/doctors/manage/new";
    }

    private String trimToEmpty(String value) {
        return value == null ? "" : value.trim();
    }
}
