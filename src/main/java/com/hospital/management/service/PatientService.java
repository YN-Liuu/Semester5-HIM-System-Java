package com.hospital.management.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.hospital.management.entity.Patient;

import java.time.LocalDate;

/**
 * 病人住院记录服务接口（patient）。
 * 一条记录代表一次住院（simple 设计），住院号由本层生成，出院后记录与 bed_id 一并保留。
 */
public interface PatientService extends IService<Patient> {

    /**
     * 入院登记，可选择同时分配床位。
     *
     * @param name          姓名，必填
     * @param gender        性别，仅允许 M / F
     * @param address       家庭地址，可为空
     * @param admissionDate 入院日期，必填
     * @param bedId         分配的病床编号，为空表示暂不分床
     * @return 写入后的住院记录（含自动生成的住院号）
     */
    Patient admit(String name, String gender, String address, LocalDate admissionDate, String bedId);

    /**
     * 修改患者基本信息，仅限姓名、性别、家庭地址。
     */
    void updateBasicInfo(String admissionNo, String name, String gender, String address);

    /**
     * 为尚未分床的在院患者分配床位。
     */
    void assignBed(String admissionNo, String bedId);

    /**
     * 在院患者转床：抢占新床、释放旧床、更新患者床位信息。
     */
    void transferBed(String admissionNo, String newBedId);

    /**
     * 办理出院：写入出院日期并释放床位，保留历史床位信息。
     */
    void discharge(String admissionNo, LocalDate dischargeDate);

    /**
     * 删除住院记录，存在任何业务关联时拒绝删除。
     */
    void deleteRecord(String admissionNo);
}
