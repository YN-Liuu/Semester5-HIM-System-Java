package com.hospital.management;

import com.hospital.management.service.SurgeryService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.time.LocalDate;
import java.time.LocalTime;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 手术排期校验能力测试。
 * 只覆盖"同一天 + 同一开始时间"的精确冲突，以及手术日期与住院区间的关系；
 * 系统没有结束时间，故不测试区间重叠。
 */
@SpringBootTest
class SurgeryServiceTest {

    @Autowired
    private SurgeryService surgeryService;

    // ================= 手术室冲突 =================

    @Test
    @DisplayName("同一手术室、同日、同一开始时间判定为冲突")
    void roomConflictDetected() {
        // S20261202001：OR01 / 2026-12-02 / 09:00
        assertTrue(surgeryService.hasRoomConflict("OR01", LocalDate.of(2026, 12, 2), LocalTime.of(9, 0), null));
    }

    @Test
    @DisplayName("同一手术室、同日、不同开始时间不冲突")
    void roomNoConflictWhenTimeDiffers() {
        assertFalse(surgeryService.hasRoomConflict("OR01", LocalDate.of(2026, 12, 2), LocalTime.of(10, 0), null));
        assertFalse(surgeryService.hasRoomConflict("OR01", LocalDate.of(2026, 12, 2), LocalTime.of(8, 0), null));
    }

    @Test
    @DisplayName("不同手术室、同日、同一开始时间不冲突")
    void roomNoConflictWhenRoomDiffers() {
        assertFalse(surgeryService.hasRoomConflict("OR02", LocalDate.of(2026, 12, 2), LocalTime.of(9, 0), null));
    }

    @Test
    @DisplayName("编辑时排除当前手术编号后不再冲突")
    void roomConflictExcludesSelf() {
        assertTrue(surgeryService.hasRoomConflict("OR01", LocalDate.of(2026, 12, 2), LocalTime.of(9, 0), null));
        assertFalse(surgeryService.hasRoomConflict("OR01", LocalDate.of(2026, 12, 2), LocalTime.of(9, 0), "S20261202001"));
    }

    @Test
    @DisplayName("开始时间为空时不判定手术室冲突")
    void nullStartTimeSkipsRoomConflict() {
        assertFalse(surgeryService.hasRoomConflict("OR01", LocalDate.of(2026, 12, 2), null, null));
    }

    // ================= 主刀医生冲突 =================

    @Test
    @DisplayName("同一主刀医生、同日、同一开始时间判定为冲突")
    void doctorConflictDetected() {
        // S20261202001：D003 / 2026-12-02 / 09:00
        assertTrue(surgeryService.hasDoctorConflict("D003", LocalDate.of(2026, 12, 2), LocalTime.of(9, 0), null));
    }

    @Test
    @DisplayName("不同医生、同日、同一开始时间不冲突")
    void doctorNoConflictWhenDoctorDiffers() {
        assertFalse(surgeryService.hasDoctorConflict("D001", LocalDate.of(2026, 12, 2), LocalTime.of(9, 0), null));
    }

    @Test
    @DisplayName("同一医生、同日、不同开始时间不冲突")
    void doctorNoConflictWhenTimeDiffers() {
        assertFalse(surgeryService.hasDoctorConflict("D003", LocalDate.of(2026, 12, 2), LocalTime.of(13, 0), null));
    }

    @Test
    @DisplayName("编辑时排除当前手术编号后医生不再冲突")
    void doctorConflictExcludesSelf() {
        assertFalse(surgeryService.hasDoctorConflict("D003", LocalDate.of(2026, 12, 2), LocalTime.of(9, 0), "S20261202001"));
    }

    @Test
    @DisplayName("开始时间为空时不判定医生冲突")
    void nullStartTimeSkipsDoctorConflict() {
        assertFalse(surgeryService.hasDoctorConflict("D003", LocalDate.of(2026, 12, 2), null, null));
    }

    // ================= 住院区间 =================

    @Test
    @DisplayName("手术日期早于入院日期被拒绝")
    void dateBeforeAdmissionRejected() {
        // ZY20261201001：入院 2026-12-01
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> surgeryService.validatePatientStayPeriod("ZY20261201001", LocalDate.of(2026, 11, 30)));
        assertTrue(ex.getMessage().contains("不能早于入院日期"), "实际提示：" + ex.getMessage());
    }

    @Test
    @DisplayName("在院患者在入院之后的合法手术日期通过")
    void inHospitalDateAccepted() {
        assertDoesNotThrow(() -> surgeryService.validatePatientStayPeriod("ZY20261201001", LocalDate.of(2026, 12, 1)));
        assertDoesNotThrow(() -> surgeryService.validatePatientStayPeriod("ZY20261201001", LocalDate.of(2026, 12, 5)));
    }

    @Test
    @DisplayName("已出院患者在住院区间内（含边界）的手术日期通过")
    void dischargedPatientDateWithinStayAccepted() {
        // ZY20261125004：11-25 入院，12-06 出院
        assertDoesNotThrow(() -> surgeryService.validatePatientStayPeriod("ZY20261125004", LocalDate.of(2026, 11, 25)));
        assertDoesNotThrow(() -> surgeryService.validatePatientStayPeriod("ZY20261125004", LocalDate.of(2026, 12, 1)));
        assertDoesNotThrow(() -> surgeryService.validatePatientStayPeriod("ZY20261125004", LocalDate.of(2026, 12, 6)));
    }

    @Test
    @DisplayName("已出院患者出院日期之后的手术日期被拒绝")
    void dateAfterDischargeRejected() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> surgeryService.validatePatientStayPeriod("ZY20261125004", LocalDate.of(2026, 12, 7)));
        assertTrue(ex.getMessage().contains("不能晚于出院日期"), "实际提示：" + ex.getMessage());
    }

    @Test
    @DisplayName("患者不存在时抛出业务异常")
    void missingPatientRejected() {
        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> surgeryService.validatePatientStayPeriod("ZY-NOT-EXIST", LocalDate.of(2026, 12, 1)));
        assertTrue(ex.getMessage().contains("不存在"), "实际提示：" + ex.getMessage());
    }

    @Test
    @DisplayName("手术日期为空或住院号为空时被拒绝")
    void blankArgumentsRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> surgeryService.validatePatientStayPeriod("ZY20261201001", null));
        assertThrows(IllegalArgumentException.class,
                () -> surgeryService.validatePatientStayPeriod("", LocalDate.of(2026, 12, 1)));
    }
}
