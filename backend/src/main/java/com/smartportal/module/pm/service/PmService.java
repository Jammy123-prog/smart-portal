package com.smartportal.module.pm.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.smartportal.common.BusinessException;
import com.smartportal.common.ErrorCode;
import com.smartportal.module.pm.entity.PmApprovalDO;
import com.smartportal.module.pm.entity.PmBlockerDO;
import com.smartportal.module.pm.entity.PmChildDO;
import com.smartportal.module.pm.entity.PmLogDO;
import com.smartportal.module.pm.entity.PmMilestoneDO;
import com.smartportal.module.pm.entity.PmProjectDO;
import com.smartportal.module.pm.entity.PmResourceDO;
import com.smartportal.module.pm.mapper.PmApprovalMapper;
import com.smartportal.module.pm.mapper.PmBlockerMapper;
import com.smartportal.module.pm.mapper.PmLogMapper;
import com.smartportal.module.pm.mapper.PmMilestoneMapper;
import com.smartportal.module.pm.mapper.PmProjectMapper;
import com.smartportal.module.pm.mapper.PmResourceMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 项目管理助手：记录手头的项目及其进度、到期时间，下挂进展记录、节点、卡点、所需资源与审批。
 * 列表为每个项目汇总未完成的明细数量，并标出逾期与即将到期。
 */
@Service
@RequiredArgsConstructor
public class PmService {

    public static final String ACTIVE = "active";
    public static final String PAUSED = "paused";
    public static final String DONE = "done";
    public static final String CLOSED = "closed";
    public static final Set<String> STATUSES = Set.of(ACTIVE, PAUSED, DONE, CLOSED);
    public static final Map<String, String> STATUS_LABELS = Map.of(
            ACTIVE, "进行中", PAUSED, "已暂停", DONE, "已完成", CLOSED, "已终止");

    public static final String HIGH = "high";
    public static final String NORMAL = "normal";
    public static final String LOW = "low";
    public static final Set<String> PRIORITIES = Set.of(HIGH, NORMAL, LOW);
    public static final Map<String, String> PRIORITY_LABELS = Map.of(HIGH, "高", NORMAL, "普通", LOW, "低");

    public static final String PENDING = "pending";
    public static final String OPEN = "open";

    /** 到期前多少天算“即将到期” */
    public static final int DUE_SOON_DAYS = 7;

    private static final int AGENDA_DAYS = 14;
    private static final int AGENDA_LIMIT = 12;

    private final PmProjectMapper projectMapper;
    private final PmLogMapper logMapper;
    private final PmMilestoneMapper milestoneMapper;
    private final PmBlockerMapper blockerMapper;
    private final PmResourceMapper resourceMapper;
    private final PmApprovalMapper approvalMapper;

    public record ProjectReq(String name, String description, String status, String priority, Integer progress,
                             LocalDate startDate, LocalDate dueDate, String leader) {
    }

    public record MilestoneReq(String title, LocalDate dueDate, String status, LocalDate doneDate) {
    }

    public record BlockerReq(String title, String detail, String owner, LocalDate raisedDate, String status,
                             LocalDate resolvedDate, String resolution) {
    }

    public record ResourceReq(String name, String amount, String status, String note) {
    }

    public record ApprovalReq(String title, String approver, LocalDate submitDate, String status, LocalDate resultDate,
                              String remark) {
    }

    public record LogReq(LocalDate workDate, String content, Integer progress) {
    }

    /** 项目及其汇总信息；overdue 为已过到期日仍未完成，dueSoon 为 DUE_SOON_DAYS 天内到期 */
    public record Item(PmProjectDO project, long milestoneTotal, long milestoneDone, String nextMilestone,
                       LocalDate nextMilestoneDate, long openBlockers, long pendingResources, long pendingApprovals,
                       boolean overdue, boolean dueSoon) {
    }

    public record Detail(List<PmLogDO> logs, List<PmMilestoneDO> milestones, List<PmBlockerDO> blockers,
                         List<PmResourceDO> resources, List<PmApprovalDO> approvals) {
    }

    /** 近期议程中的一项：kind 为 project 项目到期 / milestone 节点 / approval 审批 / blocker 卡点 */
    public record Agenda(String kind, String text, LocalDate date, Long projectId) {
    }

    /** 各状态的项目数量、逾期与即将到期的数量，以及近期需要处理的事项 */
    public record Overview(long total, long active, long paused, long done, long overdue, long dueSoon, long blocked,
                           long awaitingApproval, long milestoneOpen, List<Agenda> agenda) {
    }

    public record CsvFile(byte[] bytes, String name) {
    }

    // ---------- 项目 ----------

    public List<Item> list(Long userId, String keyword, String status) {
        LambdaQueryWrapper<PmProjectDO> q = Wrappers.lambdaQuery(PmProjectDO.class).eq(PmProjectDO::getUserId, userId);
        if (StringUtils.hasText(keyword)) {
            String kw = keyword.trim();
            q.and(w -> w.like(PmProjectDO::getName, kw).or().like(PmProjectDO::getDescription, kw));
        }
        if (StringUtils.hasText(status)) {
            q.eq(PmProjectDO::getStatus, status.trim());
        }
        List<PmProjectDO> projects = projectMapper.selectList(q);
        List<Long> ids = projects.stream().map(PmProjectDO::getId).collect(Collectors.toList());
        Map<Long, List<PmMilestoneDO>> milestones = group(milestoneMapper, ids);
        Map<Long, List<PmBlockerDO>> blockers = group(blockerMapper, ids);
        Map<Long, List<PmResourceDO>> resources = group(resourceMapper, ids);
        Map<Long, List<PmApprovalDO>> approvals = group(approvalMapper, ids);
        LocalDate today = LocalDate.now();

        return projects.stream()
                .map(p -> item(p, today, milestones.get(p.getId()), blockers.get(p.getId()),
                        resources.get(p.getId()), approvals.get(p.getId())))
                // 未完成的在前；优先级高的在前；到期日近的在前
                .sorted(Comparator
                        .comparing((Item i) -> finished(i.project()))
                        .thenComparing(i -> weight(i.project().getPriority()))
                        .thenComparing(PmService::dueSort, Comparator.nullsLast(Comparator.naturalOrder())))
                .collect(Collectors.toList());
    }

    private static Item item(PmProjectDO p, LocalDate today, List<PmMilestoneDO> milestones, List<PmBlockerDO> blockers,
                             List<PmResourceDO> resources, List<PmApprovalDO> approvals) {
        List<PmMilestoneDO> ms = milestones == null ? List.of() : milestones;
        long done = ms.stream().filter(m -> "done".equals(m.getStatus())).count();
        // 下一个节点：未完成节点中到期日最早的（没有到期日的排最后）
        PmMilestoneDO next = ms.stream()
                .filter(m -> !"done".equals(m.getStatus()))
                .min(Comparator.comparing(PmMilestoneDO::getDueDate, Comparator.nullsLast(Comparator.naturalOrder())))
                .orElse(null);
        boolean fin = finished(p);
        LocalDate due = p.getDueDate();
        boolean overdue = !fin && due != null && due.isBefore(today);
        boolean dueSoon = !fin && !overdue && due != null && !due.isAfter(today.plusDays(DUE_SOON_DAYS));
        return new Item(p, ms.size(), done, next == null ? null : next.getTitle(), next == null ? null : next.getDueDate(),
                count(blockers, PmBlockerDO::getStatus, OPEN), count(resources, PmResourceDO::getStatus, PENDING),
                count(approvals, PmApprovalDO::getStatus, PENDING), overdue, dueSoon);
    }

    private static <T extends PmChildDO> long count(List<T> list, Function<T, String> statusOf, String status) {
        return list == null ? 0 : list.stream().filter(c -> status.equals(statusOf.apply(c))).count();
    }

    private static boolean finished(PmProjectDO p) {
        return DONE.equals(p.getStatus()) || CLOSED.equals(p.getStatus());
    }

    private static int weight(String priority) {
        return HIGH.equals(priority) ? 0 : LOW.equals(priority) ? 2 : 1;
    }

    /** 用于排序的到期日；已完成的排最后 */
    private static LocalDate dueSort(Item i) {
        return finished(i.project()) ? null : i.project().getDueDate();
    }

    private <T extends PmChildDO> Map<Long, List<T>> group(BaseMapper<T> mapper, List<Long> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        return mapper.selectList(Wrappers.<T>query().in("project_id", ids)).stream()
                .collect(Collectors.groupingBy(c -> c.getProjectId()));
    }

    public Detail detail(Long userId, Long id) {
        PmProjectDO p = requireProject(userId, id);
        return new Detail(
                logMapper.selectList(Wrappers.<PmLogDO>lambdaQuery().eq(PmLogDO::getProjectId, id)
                        .orderByDesc(PmLogDO::getWorkDate).orderByDesc(PmLogDO::getId)),
                milestoneMapper.selectList(Wrappers.<PmMilestoneDO>lambdaQuery().eq(PmMilestoneDO::getProjectId, id)
                        .orderByAsc(PmMilestoneDO::getDueDate).orderByAsc(PmMilestoneDO::getId)),
                blockerMapper.selectList(Wrappers.<PmBlockerDO>lambdaQuery().eq(PmBlockerDO::getProjectId, id)
                        .orderByDesc(PmBlockerDO::getRaisedDate).orderByDesc(PmBlockerDO::getId)),
                resourceMapper.selectList(Wrappers.<PmResourceDO>lambdaQuery().eq(PmResourceDO::getProjectId, id)
                        .orderByAsc(PmResourceDO::getId)),
                approvalMapper.selectList(Wrappers.<PmApprovalDO>lambdaQuery().eq(PmApprovalDO::getProjectId, id)
                        .orderByDesc(PmApprovalDO::getSubmitDate).orderByDesc(PmApprovalDO::getId)));
    }

    public PmProjectDO addProject(Long userId, ProjectReq req) {
        return saveProject(userId, null, req);
    }

    public PmProjectDO updateProject(Long userId, Long id, ProjectReq req) {
        return saveProject(userId, id, req);
    }

    private PmProjectDO saveProject(Long userId, Long id, ProjectReq req) {
        String name = required(req.name(), 100, "请填写项目名称");
        String description = optional(req.description(), 2000, "项目简介");
        String status = pick(req.status(), STATUSES, ACTIVE);
        String priority = pick(req.priority(), PRIORITIES, NORMAL);
        int progress = req.progress() == null ? 0 : req.progress();
        if (progress < 0 || progress > 100) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "进度应在 0 到 100 之间");
        }
        if (req.startDate() != null && req.dueDate() != null && req.dueDate().isBefore(req.startDate())) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "到期日期不能早于开始日期");
        }
        String leader = optional(req.leader(), 100, "审批领导");

        PmProjectDO p = id == null ? new PmProjectDO() : requireProject(userId, id);
        p.setUserId(userId);
        p.setName(name);
        p.setDescription(description);
        p.setStatus(status);
        p.setPriority(priority);
        p.setProgress(progress);
        p.setStartDate(req.startDate());
        p.setDueDate(req.dueDate());
        p.setLeader(leader);
        if (id == null) {
            projectMapper.insert(p);
        } else {
            // 逐字段赋值，清空的字段也能保存为空
            projectMapper.update(null, Wrappers.<PmProjectDO>lambdaUpdate().eq(PmProjectDO::getId, id)
                    .set(PmProjectDO::getName, name).set(PmProjectDO::getDescription, description)
                    .set(PmProjectDO::getStatus, status).set(PmProjectDO::getPriority, priority)
                    .set(PmProjectDO::getProgress, progress).set(PmProjectDO::getStartDate, req.startDate())
                    .set(PmProjectDO::getDueDate, req.dueDate()).set(PmProjectDO::getLeader, leader));
        }
        return p;
    }

    /** 删除项目及其全部明细 */
    @Transactional
    public void deleteProject(Long userId, Long id) {
        requireProject(userId, id);
        deleteChildren(id, logMapper);
        deleteChildren(id, milestoneMapper);
        deleteChildren(id, blockerMapper);
        deleteChildren(id, resourceMapper);
        deleteChildren(id, approvalMapper);
        projectMapper.deleteById(id);
    }

    private <T extends PmChildDO> void deleteChildren(Long projectId, BaseMapper<T> mapper) {
        mapper.delete(Wrappers.<T>query().eq("project_id", projectId));
    }

    // ---------- 进展记录 ----------

    public PmLogDO addLog(Long userId, Long projectId, LogReq req) {
        requireProject(userId, projectId);
        String content = required(req.content(), 2000, "请填写进展内容");
        if (req.progress() != null && (req.progress() < 0 || req.progress() > 100)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "进度应在 0 到 100 之间");
        }
        PmLogDO log = new PmLogDO();
        log.setProjectId(projectId);
        log.setWorkDate(req.workDate() == null ? LocalDate.now() : req.workDate());
        log.setContent(content);
        log.setProgress(req.progress());
        logMapper.insert(log);
        // 填写了进度时，同步更新项目进度
        if (req.progress() != null) {
            projectMapper.update(null, Wrappers.<PmProjectDO>lambdaUpdate().eq(PmProjectDO::getId, projectId)
                    .set(PmProjectDO::getProgress, req.progress()));
        }
        return log;
    }

    public PmLogDO updateLog(Long userId, Long projectId, Long id, LogReq req) {
        log(userId, projectId, id);
        String content = required(req.content(), 2000, "请填写进展内容");
        if (req.progress() != null && (req.progress() < 0 || req.progress() > 100)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "进度应在 0 到 100 之间");
        }
        PmLogDO log = new PmLogDO();
        log.setId(id);
        log.setProjectId(projectId);
        log.setWorkDate(req.workDate() == null ? LocalDate.now() : req.workDate());
        log.setContent(content);
        log.setProgress(req.progress());
        logMapper.update(null, Wrappers.<PmLogDO>lambdaUpdate().eq(PmLogDO::getId, id)
                .set(PmLogDO::getWorkDate, log.getWorkDate()).set(PmLogDO::getContent, content)
                .set(PmLogDO::getProgress, req.progress()));
        return log;
    }

    public void deleteLog(Long userId, Long projectId, Long id) {
        logMapper.deleteById(log(userId, projectId, id).getId());
    }

    private PmLogDO log(Long userId, Long projectId, Long id) {
        return child(userId, projectId, id, logMapper);
    }

    // ---------- 节点 ----------

    public PmMilestoneDO addMilestone(Long userId, Long projectId, MilestoneReq req) {
        requireProject(userId, projectId);
        PmMilestoneDO m = milestone(projectId, null, req);
        milestoneMapper.insert(m);
        return m;
    }

    public PmMilestoneDO updateMilestone(Long userId, Long projectId, Long id, MilestoneReq req) {
        child(userId, projectId, id, milestoneMapper);
        milestoneMapper.update(null, Wrappers.<PmMilestoneDO>lambdaUpdate().eq(PmMilestoneDO::getId, id)
                .set(PmMilestoneDO::getTitle, required(req.title(), 200, "请填写节点名称"))
                .set(PmMilestoneDO::getDueDate, req.dueDate())
                .set(PmMilestoneDO::getStatus, "done".equals(req.status()) ? "done" : PENDING)
                // 已完成的节点没有完成日期时记为今天；未完成的节点清空完成日期
                .set(PmMilestoneDO::getDoneDate, "done".equals(req.status())
                        ? (req.doneDate() == null ? LocalDate.now() : req.doneDate()) : null));
        return milestone(projectId, id, req);
    }

    public void deleteMilestone(Long userId, Long projectId, Long id) {
        milestoneMapper.deleteById(child(userId, projectId, id, milestoneMapper).getId());
    }

    private static PmMilestoneDO milestone(Long projectId, Long id, MilestoneReq req) {
        boolean done = "done".equals(req.status());
        PmMilestoneDO m = new PmMilestoneDO();
        m.setId(id);
        m.setProjectId(projectId);
        m.setTitle(required(req.title(), 200, "请填写节点名称"));
        m.setDueDate(req.dueDate());
        m.setStatus(done ? "done" : PENDING);
        m.setDoneDate(done ? (req.doneDate() == null ? LocalDate.now() : req.doneDate()) : null);
        return m;
    }

    // ---------- 卡点 ----------

    public PmBlockerDO addBlocker(Long userId, Long projectId, BlockerReq req) {
        requireProject(userId, projectId);
        PmBlockerDO b = blocker(projectId, null, req);
        blockerMapper.insert(b);
        return b;
    }

    public PmBlockerDO updateBlocker(Long userId, Long projectId, Long id, BlockerReq req) {
        child(userId, projectId, id, blockerMapper);
        PmBlockerDO b = blocker(projectId, id, req);
        blockerMapper.update(null, Wrappers.<PmBlockerDO>lambdaUpdate().eq(PmBlockerDO::getId, id)
                .set(PmBlockerDO::getTitle, b.getTitle()).set(PmBlockerDO::getDetail, b.getDetail())
                .set(PmBlockerDO::getOwner, b.getOwner()).set(PmBlockerDO::getRaisedDate, b.getRaisedDate())
                .set(PmBlockerDO::getStatus, b.getStatus()).set(PmBlockerDO::getResolvedDate, b.getResolvedDate())
                .set(PmBlockerDO::getResolution, b.getResolution()));
        return b;
    }

    public void deleteBlocker(Long userId, Long projectId, Long id) {
        blockerMapper.deleteById(child(userId, projectId, id, blockerMapper).getId());
    }

    private static PmBlockerDO blocker(Long projectId, Long id, BlockerReq req) {
        boolean resolved = "resolved".equals(req.status());
        PmBlockerDO b = new PmBlockerDO();
        b.setId(id);
        b.setProjectId(projectId);
        b.setTitle(required(req.title(), 200, "请填写卡点"));
        b.setDetail(optional(req.detail(), 2000, "卡点说明"));
        b.setOwner(optional(req.owner(), 100, "协调人"));
        b.setRaisedDate(req.raisedDate() == null ? LocalDate.now() : req.raisedDate());
        b.setStatus(resolved ? "resolved" : OPEN);
        // 已解决的卡点没有解决日期时记为今天；未解决的卡点清空解决信息
        b.setResolvedDate(resolved ? (req.resolvedDate() == null ? LocalDate.now() : req.resolvedDate()) : null);
        b.setResolution(resolved ? optional(req.resolution(), 2000, "解决办法") : null);
        return b;
    }

    // ---------- 所需资源 ----------

    public PmResourceDO addResource(Long userId, Long projectId, ResourceReq req) {
        requireProject(userId, projectId);
        PmResourceDO r = resource(projectId, null, req);
        resourceMapper.insert(r);
        return r;
    }

    public PmResourceDO updateResource(Long userId, Long projectId, Long id, ResourceReq req) {
        child(userId, projectId, id, resourceMapper);
        PmResourceDO r = resource(projectId, id, req);
        resourceMapper.update(null, Wrappers.<PmResourceDO>lambdaUpdate().eq(PmResourceDO::getId, id)
                .set(PmResourceDO::getName, r.getName()).set(PmResourceDO::getAmount, r.getAmount())
                .set(PmResourceDO::getStatus, r.getStatus()).set(PmResourceDO::getNote, r.getNote()));
        return r;
    }

    public void deleteResource(Long userId, Long projectId, Long id) {
        resourceMapper.deleteById(child(userId, projectId, id, resourceMapper).getId());
    }

    private static PmResourceDO resource(Long projectId, Long id, ResourceReq req) {
        PmResourceDO r = new PmResourceDO();
        r.setId(id);
        r.setProjectId(projectId);
        r.setName(required(req.name(), 100, "请填写资源名称"));
        r.setAmount(optional(req.amount(), 100, "数量"));
        r.setStatus("ready".equals(req.status()) ? "ready" : PENDING);
        r.setNote(optional(req.note(), 500, "备注"));
        return r;
    }

    // ---------- 审批 ----------

    public PmApprovalDO addApproval(Long userId, Long projectId, ApprovalReq req) {
        PmProjectDO p = requireProject(userId, projectId);
        PmApprovalDO a = approval(projectId, null, req);
        // 没有指定审批领导时，默认用项目上设置的审批领导
        if (a.getApprover() == null) {
            a.setApprover(p.getLeader());
        }
        approvalMapper.insert(a);
        return a;
    }

    public PmApprovalDO updateApproval(Long userId, Long projectId, Long id, ApprovalReq req) {
        child(userId, projectId, id, approvalMapper);
        PmApprovalDO a = approval(projectId, id, req);
        approvalMapper.update(null, Wrappers.<PmApprovalDO>lambdaUpdate().eq(PmApprovalDO::getId, id)
                .set(PmApprovalDO::getTitle, a.getTitle()).set(PmApprovalDO::getApprover, a.getApprover())
                .set(PmApprovalDO::getSubmitDate, a.getSubmitDate()).set(PmApprovalDO::getStatus, a.getStatus())
                .set(PmApprovalDO::getResultDate, a.getResultDate()).set(PmApprovalDO::getRemark, a.getRemark()));
        return a;
    }

    public void deleteApproval(Long userId, Long projectId, Long id) {
        approvalMapper.deleteById(child(userId, projectId, id, approvalMapper).getId());
    }

    private static PmApprovalDO approval(Long projectId, Long id, ApprovalReq req) {
        String status = Set.of("approved", "rejected").contains(req.status() == null ? "" : req.status())
                ? req.status() : PENDING;
        boolean decided = !PENDING.equals(status);
        PmApprovalDO a = new PmApprovalDO();
        a.setId(id);
        a.setProjectId(projectId);
        a.setTitle(required(req.title(), 200, "请填写审批事项"));
        a.setApprover(optional(req.approver(), 100, "审批领导"));
        a.setSubmitDate(req.submitDate() == null ? LocalDate.now() : req.submitDate());
        a.setStatus(status);
        // 已有结果的审批没有结果日期时记为今天；审批中的清空结果日期
        a.setResultDate(decided ? (req.resultDate() == null ? LocalDate.now() : req.resultDate()) : null);
        a.setRemark(optional(req.remark(), 1000, "备注"));
        return a;
    }

    // ---------- 总览 ----------

    public Overview overview(Long userId) {
        List<Item> items = list(userId, null, null);
        List<Item> open = items.stream().filter(i -> !finished(i.project())).collect(Collectors.toList());
        long blocked = open.stream().filter(i -> i.openBlockers() > 0).count();
        long awaiting = open.stream().filter(i -> i.pendingApprovals() > 0).count();
        long milestoneOpen = items.stream().filter(i -> !finished(i.project()))
                .mapToLong(i -> i.milestoneTotal() - i.milestoneDone()).sum();

        // 近期议程：未完成项目中，已到期和 AGENDA_DAYS 天内到期的事项，按日期排列
        LocalDate today = LocalDate.now();
        LocalDate until = today.plusDays(AGENDA_DAYS);
        List<Agenda> agenda = new ArrayList<>();
        for (Item i : open) {
            PmProjectDO p = i.project();
            Detail d = detail(userId, p.getId());
            if (i.dueSoon() || i.overdue()) {
                agenda.add(new Agenda("project", "项目到期：" + p.getName(), p.getDueDate(), p.getId()));
            }
            for (PmMilestoneDO m : d.milestones()) {
                if (!"done".equals(m.getStatus()) && inWindow(m.getDueDate(), today, until)) {
                    agenda.add(new Agenda("milestone", "节点：" + p.getName() + " · " + m.getTitle(), m.getDueDate(), p.getId()));
                }
            }
            for (PmApprovalDO a : d.approvals()) {
                if (PENDING.equals(a.getStatus()) && inWindow(a.getSubmitDate(), today, until)) {
                    agenda.add(new Agenda("approval", "审批中：" + p.getName() + " · " + a.getTitle()
                            + (a.getApprover() == null ? "" : "（" + a.getApprover() + "）"), a.getSubmitDate(), p.getId()));
                }
            }
            for (PmBlockerDO b : d.blockers()) {
                if (OPEN.equals(b.getStatus()) && inWindow(b.getRaisedDate(), today, until)) {
                    agenda.add(new Agenda("blocker", "卡点：" + p.getName() + " · " + b.getTitle(), b.getRaisedDate(), p.getId()));
                }
            }
        }
        agenda.sort(Comparator.comparing(Agenda::date, Comparator.nullsLast(Comparator.naturalOrder())));
        return new Overview(items.size(),
                countStatus(items, ACTIVE), countStatus(items, PAUSED), countStatus(items, DONE),
                items.stream().filter(Item::overdue).count(), items.stream().filter(Item::dueSoon).count(),
                blocked, awaiting, milestoneOpen,
                agenda.stream().limit(AGENDA_LIMIT).collect(Collectors.toList()));
    }

    /** 已过期或在截止日之前（含截止日） */
    private static boolean inWindow(LocalDate date, LocalDate today, LocalDate until) {
        return date != null && !date.isAfter(until);
    }

    private static long countStatus(List<Item> items, String status) {
        return items.stream().filter(i -> status.equals(i.project().getStatus())).count();
    }

    // ---------- 导出 ----------

    public CsvFile exportCsv(Long userId, String status) {
        List<Item> items = list(userId, null, status);
        StringBuilder sb = new StringBuilder("\uFEFF");
        sb.append("项目名称,状态,优先级,进度,开始日期,到期日期,审批领导,节点,未解决卡点,未到位资源,审批中,项目简介\r\n");
        for (Item i : items) {
            PmProjectDO p = i.project();
            sb.append(csv(p.getName())).append(',')
                    .append(csv(STATUS_LABELS.getOrDefault(p.getStatus(), p.getStatus()))).append(',')
                    .append(csv(PRIORITY_LABELS.getOrDefault(p.getPriority(), p.getPriority()))).append(',')
                    .append(p.getProgress() == null ? 0 : p.getProgress()).append(',')
                    .append(csv(p.getStartDate() == null ? "" : p.getStartDate().toString())).append(',')
                    .append(csv(p.getDueDate() == null ? "" : p.getDueDate().toString())).append(',')
                    .append(csv(p.getLeader())).append(',')
                    .append(csv(i.milestoneDone() + "/" + i.milestoneTotal())).append(',')
                    .append(i.openBlockers()).append(',').append(i.pendingResources()).append(',')
                    .append(i.pendingApprovals()).append(',').append(csv(p.getDescription())).append("\r\n");
        }
        return new CsvFile(sb.toString().getBytes(StandardCharsets.UTF_8), "项目清单-" + LocalDate.now() + ".csv");
    }

    // ---------- 内部 ----------

    private PmProjectDO requireProject(Long userId, Long id) {
        PmProjectDO p = id == null ? null : projectMapper.selectById(id);
        if (p == null || !userId.equals(p.getUserId())) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "项目不存在");
        }
        return p;
    }

    /** 取出属于该项目的明细，并确认项目属于当前用户 */
    private <T extends PmChildDO> T child(Long userId, Long projectId, Long id, BaseMapper<T> mapper) {
        requireProject(userId, projectId);
        T c = id == null ? null : mapper.selectById(id);
        if (c == null || !projectId.equals(c.getProjectId())) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "记录不存在");
        }
        return c;
    }

    private static String required(String s, int max, String message) {
        if (!StringUtils.hasText(s)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, message);
        }
        String v = s.trim();
        if (v.length() > max) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, message.replace("请填写", "") + "最长 " + max + " 字");
        }
        return v;
    }

    /** 可选文本：没有内容时返回空值 */
    private static String optional(String s, int max, String label) {
        if (!StringUtils.hasText(s)) {
            return null;
        }
        String v = s.trim();
        if (v.length() > max) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, label + "最长 " + max + " 字");
        }
        return v;
    }

    private static String pick(String value, Set<String> allowed, String fallback) {
        return value != null && allowed.contains(value.trim()) ? value.trim() : fallback;
    }

    private static String csv(String s) {
        String v = s == null ? "" : s;
        if (!v.isEmpty() && "=+-@\t\r".indexOf(v.charAt(0)) >= 0) {
            v = "'" + v;
        }
        return '"' + v.replace("\"", "\"\"") + '"';
    }
}
