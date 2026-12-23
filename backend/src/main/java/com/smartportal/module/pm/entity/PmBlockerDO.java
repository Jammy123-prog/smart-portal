package com.smartportal.module.pm.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDate;

/** 卡点：阻碍项目推进的问题 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("pm_blocker")
public class PmBlockerDO extends PmChildDO {

    private String title;

    private String detail;

    /** 负责协调解决的人 */
    private String owner;

    private LocalDate raisedDate;

    /** open 未解决 / resolved 已解决 */
    private String status;

    private LocalDate resolvedDate;

    private String resolution;
}
