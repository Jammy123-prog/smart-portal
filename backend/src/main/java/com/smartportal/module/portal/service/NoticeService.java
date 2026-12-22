package com.smartportal.module.portal.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.smartportal.common.BusinessException;
import com.smartportal.common.ErrorCode;
import com.smartportal.module.portal.entity.NoticeDO;
import com.smartportal.module.portal.entity.NoticeReadDO;
import com.smartportal.module.portal.mapper.NoticeMapper;
import com.smartportal.module.portal.mapper.NoticeReadMapper;
import com.smartportal.security.UserMapper;
import com.smartportal.security.UserDO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 管理员公告：发布、撤下、删除，以及每个用户的已读状态 */
@Service
@RequiredArgsConstructor
public class NoticeService {

    private static final Set<String> LEVELS = Set.of("info", "success", "warning", "danger");
    /** 通知中心里最多展示的公告数 */
    private static final int VISIBLE = 20;
    private static final int TITLE_MAX = 100;
    private static final int CONTENT_MAX = 2000;

    public record NoticeReq(String title, String content, String level, String link) {
    }

    public record NoticeItem(Long id, String title, String content, String level, String link, Integer status,
                             LocalDateTime createTime, boolean read, Long createBy, String createByName) {
    }

    private final NoticeMapper noticeMapper;
    private final NoticeReadMapper readMapper;
    private final UserMapper userMapper;

    @Transactional
    public NoticeDO publish(Long userId, NoticeReq req) {
        if (req == null || req.title() == null || req.title().trim().isEmpty()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "公告标题不能为空");
        }
        if (req.title().trim().length() > TITLE_MAX) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "公告标题最长 " + TITLE_MAX + " 字");
        }
        String content = req.content() == null ? "" : req.content().trim();
        if (content.length() > CONTENT_MAX) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "公告内容最长 " + CONTENT_MAX + " 字");
        }
        String level = req.level() == null ? "info" : req.level();
        if (!LEVELS.contains(level)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "公告类型无效");
        }
        String link = req.link() == null ? "" : req.link().trim();
        boolean internal = link.startsWith("/") && !link.startsWith("//") && !link.startsWith("/\\");
        if (!link.isEmpty() && !internal && !link.startsWith("http://") && !link.startsWith("https://")) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "跳转地址需以 / 开头的门户路径，或 http(s) 网址");
        }
        NoticeDO n = new NoticeDO();
        n.setTitle(req.title().trim());
        n.setContent(content);
        n.setLevel(level);
        n.setLink(link);
        n.setStatus(1);
        n.setCreateBy(userId);
        noticeMapper.insert(n);
        return n;
    }

    /** 发布中的公告（新的在前），带当前用户的已读状态 */
    public List<NoticeItem> active(Long userId) {
        List<NoticeDO> list = noticeMapper.selectList(Wrappers.<NoticeDO>lambdaQuery()
                .eq(NoticeDO::getStatus, 1)
                .orderByDesc(NoticeDO::getCreateTime).orderByDesc(NoticeDO::getId)
                .last("limit " + VISIBLE));
        if (list.isEmpty()) {
            return List.of();
        }
        Set<Long> read = readIds(userId, list.stream().map(NoticeDO::getId).toList());
        List<NoticeItem> out = new ArrayList<>();
        for (NoticeDO n : list) {
            out.add(new NoticeItem(n.getId(), n.getTitle(), n.getContent(), n.getLevel(), n.getLink(), n.getStatus(),
                    n.getCreateTime(), read.contains(n.getId()), n.getCreateBy(), null));
        }
        return out;
    }

    /** 全部公告（含已撤下），供管理员管理，带发布人 */
    public List<NoticeItem> all() {
        List<NoticeDO> list = noticeMapper.selectList(Wrappers.<NoticeDO>lambdaQuery()
                .orderByDesc(NoticeDO::getCreateTime).orderByDesc(NoticeDO::getId));
        Map<Long, String> names = new HashMap<>();
        List<Long> ids = list.stream().map(NoticeDO::getCreateBy).filter(java.util.Objects::nonNull).distinct().toList();
        if (!ids.isEmpty()) {
            for (UserDO u : userMapper.selectBatchIds(ids)) {
                names.put(u.getId(), u.getNickname() == null || u.getNickname().isBlank() ? u.getUsername() : u.getNickname());
            }
        }
        List<NoticeItem> out = new ArrayList<>();
        for (NoticeDO n : list) {
            out.add(new NoticeItem(n.getId(), n.getTitle(), n.getContent(), n.getLevel(), n.getLink(), n.getStatus(),
                    n.getCreateTime(), false, n.getCreateBy(), names.get(n.getCreateBy())));
        }
        return out;
    }

    public void setStatus(Long id, int status) {
        NoticeDO n = require(id);
        n.setStatus(status);
        noticeMapper.updateById(n);
    }

    public void delete(Long id) {
        noticeMapper.deleteById(require(id).getId());
    }

    /** 标记指定公告为已读 */
    @Transactional
    public void markRead(Long userId, List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return;
        }
        Set<Long> read = readIds(userId, ids);
        for (Long id : ids) {
            if (id != null && !read.contains(id)) {
                insertRead(userId, id);
            }
        }
    }

    /** 全部公告标记为已读，返回标记的条数 */
    @Transactional
    public int markAllRead(Long userId) {
        int n = 0;
        for (NoticeItem item : active(userId)) {
            if (!item.read()) {
                insertRead(userId, item.id());
                n++;
            }
        }
        return n;
    }

    public int unreadCount(Long userId) {
        int n = 0;
        for (NoticeItem item : active(userId)) {
            n += item.read() ? 0 : 1;
        }
        return n;
    }

    private void insertRead(Long userId, Long noticeId) {
        NoticeReadDO r = new NoticeReadDO();
        r.setUserId(userId);
        r.setNoticeId(noticeId);
        r.setReadTime(LocalDateTime.now());
        readMapper.insert(r);
    }

    private Set<Long> readIds(Long userId, List<Long> ids) {
        return new HashSet<>(readMapper.selectList(Wrappers.<NoticeReadDO>lambdaQuery()
                        .select(NoticeReadDO::getNoticeId)
                        .eq(NoticeReadDO::getUserId, userId).in(NoticeReadDO::getNoticeId, ids))
                .stream().map(NoticeReadDO::getNoticeId).toList());
    }

    private NoticeDO require(Long id) {
        NoticeDO n = id == null ? null : noticeMapper.selectById(id);
        if (n == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "公告不存在");
        }
        return n;
    }
}
