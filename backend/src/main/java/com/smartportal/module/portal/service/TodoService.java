package com.smartportal.module.portal.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.smartportal.common.BusinessException;
import com.smartportal.common.ErrorCode;
import com.smartportal.module.portal.entity.TodoDO;
import com.smartportal.module.portal.mapper.TodoMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/** 待办事项（工作台“待办”小组件的数据） */
@Service
@RequiredArgsConstructor
public class TodoService {

    private static final int CONTENT_MAX = 200;

    private final TodoMapper todoMapper;

    /** 未完成的在前（新的在前），已完成的在后 */
    public List<TodoDO> list(Long userId) {
        return todoMapper.selectList(Wrappers.<TodoDO>lambdaQuery()
                .eq(TodoDO::getUserId, userId)
                .orderByAsc(TodoDO::getDone).orderByDesc(TodoDO::getCreateTime).orderByDesc(TodoDO::getId));
    }

    public TodoDO add(Long userId, String content) {
        String c = content == null ? "" : content.trim();
        if (c.isEmpty()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "待办内容不能为空");
        }
        if (c.length() > CONTENT_MAX) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "待办内容最长 " + CONTENT_MAX + " 字");
        }
        TodoDO t = new TodoDO();
        t.setUserId(userId);
        t.setContent(c);
        t.setDone(0);
        todoMapper.insert(t);
        return t;
    }

    /** 修改内容或完成状态；完成时记录完成时间，取消完成则清空 */
    public TodoDO update(Long userId, Long id, String content, Integer done) {
        TodoDO t = requireOwn(userId, id);
        if (content != null) {
            String c = content.trim();
            if (c.isEmpty()) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "待办内容不能为空");
            }
            t.setContent(c.length() > CONTENT_MAX ? c.substring(0, CONTENT_MAX) : c);
        }
        boolean wasDone = t.getDone() != null && t.getDone() == 1;
        t.setDone(done == null ? (wasDone ? 1 : 0) : (done == 1 ? 1 : 0));
        boolean isDone = t.getDone() == 1;
        // 重复标记为已完成时保留原来的完成时间
        t.setDoneTime(isDone ? (wasDone && t.getDoneTime() != null ? t.getDoneTime() : LocalDateTime.now()) : null);
        // updateById 会跳过空值，取消完成时需要显式把完成时间置空
        todoMapper.update(null, Wrappers.<TodoDO>lambdaUpdate()
                .eq(TodoDO::getId, id)
                .set(TodoDO::getContent, t.getContent())
                .set(TodoDO::getDone, t.getDone())
                .set(TodoDO::getDoneTime, t.getDoneTime()));
        return t;
    }

    public void delete(Long userId, Long id) {
        todoMapper.deleteById(requireOwn(userId, id).getId());
    }

    /** 清除已完成的待办，返回清除的数量 */
    @Transactional
    public int clearDone(Long userId) {
        List<TodoDO> done = todoMapper.selectList(Wrappers.<TodoDO>lambdaQuery()
                .eq(TodoDO::getUserId, userId).eq(TodoDO::getDone, 1));
        if (done.isEmpty()) {
            return 0;
        }
        todoMapper.deleteByIds(done.stream().map(TodoDO::getId).toList());
        return done.size();
    }

    private TodoDO requireOwn(Long userId, Long id) {
        TodoDO t = id == null ? null : todoMapper.selectById(id);
        if (t == null || !t.getUserId().equals(userId)) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "待办不存在");
        }
        return t;
    }
}
