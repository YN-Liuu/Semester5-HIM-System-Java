package com.hospital.management.controller;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.hospital.management.dto.LoginUser;
import com.hospital.management.entity.Bed;
import com.hospital.management.entity.Nurse;
import com.hospital.management.entity.Patient;
import com.hospital.management.service.BedService;
import com.hospital.management.service.NurseService;
import com.hospital.management.service.PatientService;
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
 * 病床管理。
 * 只读路径 /beds/**：ADMIN、DOCTOR、NURSE（NURSE 仅本人负责病床）；
 * 写操作路径 /beds/manage/**：仅 ADMIN，后端由 RoleInterceptor 强制。
 * is_vacant 在本模块只读展示，由后续入住/出院业务维护。
 */
@Controller
@RequestMapping("/beds")
public class BedController {

    private static final int BED_ID_MAX_LENGTH = 20;

    private static final int WARD_NO_MAX_LENGTH = 20;

    private static final int BED_NO_MAX_LENGTH = 10;

    private static final int TYPE_MAX_LENGTH = 20;

    private static final String ACTIVE_MENU = "beds";

    private final BedService bedService;

    private final NurseService nurseService;

    private final PatientService patientService;

    public BedController(BedService bedService, NurseService nurseService, PatientService patientService) {
        this.bedService = bedService;
        this.nurseService = nurseService;
        this.patientService = patientService;
    }

    /**
     * 病床列表。NURSE 仅能看到本人负责的病床。
     */
    @GetMapping
    public String list(Model model, HttpServletRequest request) {
        LoginUser loginUser = SessionUtils.requireLoginUser(request);
        boolean canManage = SessionUtils.ROLE_ADMIN.equals(loginUser.getRole());
        boolean nurseScoped = SessionUtils.ROLE_NURSE.equals(loginUser.getRole());

        List<Bed> beds = nurseScoped
                ? bedService.list(Wrappers.<Bed>lambdaQuery()
                        .eq(Bed::getNurseNo, loginUser.getBusinessId())
                        .orderByAsc(Bed::getBedId))
                : bedService.list(Wrappers.<Bed>lambdaQuery().orderByAsc(Bed::getBedId));

        model.addAttribute("beds", beds);
        model.addAttribute("inHospitalByBed", loadInHospitalPatients());
        model.addAttribute("nurseNames", loadNurseNames());
        model.addAttribute("canManage", canManage);
        model.addAttribute("activeMenu", ACTIVE_MENU);
        return "bed/list";
    }

    /**
     * 新增表单。
     */
    @GetMapping("/manage/new")
    public String createForm(Model model) {
        model.addAttribute("bed", new Bed());
        model.addAttribute("bedMode", "create");
        model.addAttribute("wardLocked", false);
        addFormOptions(model);
        return "bed/form";
    }

    /**
     * 保存新增：不写入 is_vacant，由数据库默认值置为空闲。
     */
    @PostMapping("/manage/save")
    public String save(@RequestParam(name = "bedId", required = false) String bedId,
                       @RequestParam(name = "wardNo", required = false) String wardNo,
                       @RequestParam(name = "bedNo", required = false) String bedNo,
                       @RequestParam(name = "type", required = false) String type,
                       @RequestParam(name = "nurseNo", required = false) String nurseNo,
                       RedirectAttributes redirectAttributes) {
        String normalizedId = trimToEmpty(bedId);
        String normalizedWard = trimToEmpty(wardNo);
        String normalizedBedNo = trimToEmpty(bedNo);
        String normalizedType = trimToNull(type);
        String normalizedNurseNo = trimToNull(nurseNo);

        String error = validate(normalizedId, normalizedWard, normalizedBedNo, normalizedType, normalizedNurseNo, true);
        if (error != null) {
            return failToNew(redirectAttributes, error);
        }
        if (bedService.getById(normalizedId) != null) {
            return failToNew(redirectAttributes, "病床编号 " + normalizedId + " 已存在，请更换编号");
        }
        if (existsWardBed(normalizedWard, normalizedBedNo, null)) {
            return failToNew(redirectAttributes, "病房 " + normalizedWard + " 已存在床位号 " + normalizedBedNo + "，请更换床位号");
        }

        Bed bed = new Bed();
        bed.setBedId(normalizedId);
        bed.setWardNo(normalizedWard);
        bed.setBedNo(normalizedBedNo);
        bed.setType(normalizedType);
        bed.setNurseNo(normalizedNurseNo);
        try {
            bedService.save(bed);
        } catch (DuplicateKeyException ex) {
            return failToNew(redirectAttributes, "病床编号或病房床位号已存在，请更换后重试");
        } catch (DataIntegrityViolationException ex) {
            return failToNew(redirectAttributes, "病床信息保存失败，请检查填写内容后重试");
        }

        redirectAttributes.addFlashAttribute("success", "病床 " + normalizedId + " 新增成功，初始状态为空闲");
        return "redirect:/beds";
    }

    /**
     * 编辑表单。存在在院患者时禁止修改病房号与床位号。
     */
    @GetMapping("/manage/edit/{bedId}")
    public String editForm(@PathVariable("bedId") String bedId,
                           Model model, RedirectAttributes redirectAttributes) {
        Bed bed = bedService.getById(bedId);
        if (bed == null) {
            redirectAttributes.addFlashAttribute("error", "病床 " + bedId + " 不存在或已被删除");
            return "redirect:/beds";
        }
        model.addAttribute("bed", bed);
        model.addAttribute("bedMode", "edit");
        model.addAttribute("wardLocked", hasInHospitalPatient(bedId));
        addFormOptions(model);
        return "bed/form";
    }

    /**
     * 保存编辑：只更新 ward_no、bed_no、type、nurse_no，不触碰 is_vacant 与时间戳。
     */
    @PostMapping("/manage/edit")
    public String update(@RequestParam(name = "bedId", required = false) String bedId,
                         @RequestParam(name = "wardNo", required = false) String wardNo,
                         @RequestParam(name = "bedNo", required = false) String bedNo,
                         @RequestParam(name = "type", required = false) String type,
                         @RequestParam(name = "nurseNo", required = false) String nurseNo,
                         RedirectAttributes redirectAttributes) {
        String normalizedId = trimToEmpty(bedId);
        if (normalizedId.isEmpty()) {
            redirectAttributes.addFlashAttribute("error", "病床编号不能为空");
            return "redirect:/beds";
        }
        Bed existing = bedService.getById(normalizedId);
        if (existing == null) {
            redirectAttributes.addFlashAttribute("error", "病床 " + normalizedId + " 不存在或已被删除");
            return "redirect:/beds";
        }

        String normalizedWard = trimToEmpty(wardNo);
        String normalizedBedNo = trimToEmpty(bedNo);
        String normalizedType = trimToNull(type);
        String normalizedNurseNo = trimToNull(nurseNo);

        if (hasInHospitalPatient(normalizedId)
                && (!normalizedWard.equals(existing.getWardNo()) || !normalizedBedNo.equals(existing.getBedNo()))) {
            redirectAttributes.addFlashAttribute("error",
                    "病床 " + normalizedId + " 当前有在院患者，无法修改病房号或床位号");
            return "redirect:/beds/manage/edit/" + normalizedId;
        }

        String error = validate(null, normalizedWard, normalizedBedNo, normalizedType, normalizedNurseNo, false);
        if (error != null) {
            redirectAttributes.addFlashAttribute("error", error);
            return "redirect:/beds/manage/edit/" + normalizedId;
        }
        if (existsWardBed(normalizedWard, normalizedBedNo, normalizedId)) {
            redirectAttributes.addFlashAttribute("error",
                    "病房 " + normalizedWard + " 已存在床位号 " + normalizedBedNo + "，请更换床位号");
            return "redirect:/beds/manage/edit/" + normalizedId;
        }

        // 显式 set：type / nurse_no 允许清空为 SQL NULL
        bedService.update(Wrappers.<Bed>lambdaUpdate()
                .eq(Bed::getBedId, normalizedId)
                .set(Bed::getWardNo, normalizedWard)
                .set(Bed::getBedNo, normalizedBedNo)
                .set(Bed::getType, normalizedType)
                .set(Bed::getNurseNo, normalizedNurseNo));

        redirectAttributes.addFlashAttribute("success", "病床 " + normalizedId + " 修改成功");
        return "redirect:/beds";
    }

    /**
     * 删除病床：检查全部 patient 引用，含历史住院记录。
     */
    @PostMapping("/manage/delete/{bedId}")
    public String delete(@PathVariable("bedId") String bedId, RedirectAttributes redirectAttributes) {
        if (bedService.getById(bedId) == null) {
            redirectAttributes.addFlashAttribute("error", "病床 " + bedId + " 不存在或已被删除");
            return "redirect:/beds";
        }

        long inHospitalCount = patientService.count(Wrappers.<Patient>lambdaQuery()
                .eq(Patient::getBedId, bedId)
                .isNull(Patient::getDischargeDate));
        if (inHospitalCount > 0) {
            redirectAttributes.addFlashAttribute("error", "病床 " + bedId + " 当前有在院患者，无法删除");
            return "redirect:/beds";
        }

        long historyCount = patientService.count(Wrappers.<Patient>lambdaQuery()
                .eq(Patient::getBedId, bedId));
        if (historyCount > 0) {
            redirectAttributes.addFlashAttribute("error",
                    "病床 " + bedId + " 存在 " + historyCount + " 条历史住院记录，无法删除");
            return "redirect:/beds";
        }

        try {
            bedService.removeById(bedId);
        } catch (DataIntegrityViolationException ex) {
            redirectAttributes.addFlashAttribute("error",
                    "病床 " + bedId + " 无法删除：仍存在关联的住院记录");
            return "redirect:/beds";
        }

        redirectAttributes.addFlashAttribute("success", "病床 " + bedId + " 已删除");
        return "redirect:/beds";
    }

    /**
     * 一次查询取出全部未出院住院记录，按 bed_id 分组。
     */
    private Map<String, List<Patient>> loadInHospitalPatients() {
        Map<String, List<Patient>> grouped = new HashMap<>();
        List<Patient> inHospital = patientService.list(Wrappers.<Patient>lambdaQuery()
                .isNull(Patient::getDischargeDate)
                .orderByAsc(Patient::getAdmissionNo));
        for (Patient patient : inHospital) {
            if (patient.getBedId() == null) {
                continue;
            }
            grouped.computeIfAbsent(patient.getBedId(), key -> new ArrayList<>()).add(patient);
        }
        return grouped;
    }

    private Map<String, String> loadNurseNames() {
        Map<String, String> names = new HashMap<>();
        for (Nurse nurse : nurseService.list()) {
            names.put(nurse.getNurseNo(), nurse.getName());
        }
        return names;
    }

    private boolean hasInHospitalPatient(String bedId) {
        return patientService.count(Wrappers.<Patient>lambdaQuery()
                .eq(Patient::getBedId, bedId)
                .isNull(Patient::getDischargeDate)) > 0;
    }

    private boolean existsWardBed(String wardNo, String bedNo, String excludeBedId) {
        return bedService.count(Wrappers.<Bed>lambdaQuery()
                .eq(Bed::getWardNo, wardNo)
                .eq(Bed::getBedNo, bedNo)
                .ne(excludeBedId != null, Bed::getBedId, excludeBedId)) > 0;
    }

    private void addFormOptions(Model model) {
        model.addAttribute("nurses", nurseService.list(
                Wrappers.<Nurse>lambdaQuery().orderByAsc(Nurse::getNurseNo)));
        model.addAttribute("activeMenu", ACTIVE_MENU);
    }

    private String validate(String bedId, String wardNo, String bedNo,
                            String type, String nurseNo, boolean checkBedId) {
        if (checkBedId) {
            if (bedId.isEmpty()) {
                return "病床编号不能为空";
            }
            if (bedId.length() > BED_ID_MAX_LENGTH) {
                return "病床编号长度不能超过 " + BED_ID_MAX_LENGTH + " 个字符";
            }
        }
        if (wardNo.isEmpty()) {
            return "病房号不能为空";
        }
        if (wardNo.length() > WARD_NO_MAX_LENGTH) {
            return "病房号长度不能超过 " + WARD_NO_MAX_LENGTH + " 个字符";
        }
        if (bedNo.isEmpty()) {
            return "床位号不能为空";
        }
        if (bedNo.length() > BED_NO_MAX_LENGTH) {
            return "床位号长度不能超过 " + BED_NO_MAX_LENGTH + " 个字符";
        }
        if (type != null && type.length() > TYPE_MAX_LENGTH) {
            return "病床类型长度不能超过 " + TYPE_MAX_LENGTH + " 个字符";
        }
        if (nurseNo != null && nurseService.getById(nurseNo) == null) {
            return "负责护士 " + nurseNo + " 不存在，请重新选择";
        }
        return null;
    }

    private String failToNew(RedirectAttributes redirectAttributes, String message) {
        redirectAttributes.addFlashAttribute("error", message);
        return "redirect:/beds/manage/new";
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
