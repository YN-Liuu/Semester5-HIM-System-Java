package com.hospital.management.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.hospital.management.entity.Assistance;

/**
 * 手术协助服务接口（assistance）。
 * 负责协助记录的跨表业务校验：手术、医生、护士是否存在，医生/护士二选一，
 * 角色白名单，主刀医生不得兼任协助医生，同一手术不得重复添加同一人员。
 * 数据库的 CHECK 约束与唯一键仍是并发场景下的最终兜底。
 */
public interface AssistanceService extends IService<Assistance> {

    /**
     * 新增一条协助记录。
     * 医生协助的角色只能是「第一助手」「第二助手」，护士协助的角色只能是「器械护士」「巡回护士」。
     *
     * @param assistanceNo 协助编号，管理员手工输入，不允许重复
     * @param surgeryNo    手术编号，必须真实存在
     * @param doctorNo     协助医生工号，与 nurseNo 二选一
     * @param nurseNo      协助护士工号，与 doctorNo 二选一
     * @param role         协助角色，必须符合人员类型白名单
     * @return 写入成功的协助记录
     */
    Assistance createAssistance(String assistanceNo, String surgeryNo, String doctorNo, String nurseNo, String role);

    /**
     * 修改协助记录的角色。
     * 只允许修改 role，不允许更换手术、医生或护士。
     *
     * @param assistanceNo 协助编号
     * @param role         新角色，必须符合原记录的人员类型白名单
     */
    void updateAssistanceRole(String assistanceNo, String role);

    /**
     * 统计指定手术的协助记录数量，供手术删除前引用检查使用。
     *
     * @param surgeryNo 手术编号，为空时返回 0
     * @return 协助记录数
     */
    long countBySurgery(String surgeryNo);

    /**
     * 判断指定医生是否已在指定手术的协助名单中。
     */
    boolean isDoctorAssisting(String surgeryNo, String doctorNo);

    /**
     * 判断指定护士是否已在指定手术的协助名单中。
     */
    boolean isNurseAssisting(String surgeryNo, String nurseNo);
}
