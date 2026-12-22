package com.smartportal.module.portal.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 公告已读记录：每个用户对每条公告一行 */
@Data
@TableName("portal_notice_read")
public class NoticeReadDO {

    private Long userId;

    private Long noticeId;

    private LocalDateTime readTime;
}
