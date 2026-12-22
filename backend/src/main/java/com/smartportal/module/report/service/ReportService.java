package com.smartportal.module.report.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.smartportal.common.BusinessException;
import com.smartportal.common.ErrorCode;
import com.smartportal.module.model.entity.ModelProviderDO;
import com.smartportal.module.model.service.ModelProviderService;
import com.smartportal.module.model.service.QuotaService;
import com.smartportal.module.model.service.UsageLogger;
import com.smartportal.module.model.spi.ChatMessage;
import com.smartportal.module.model.spi.ChatModelClientFactory;
import com.smartportal.module.model.spi.ChatRequest;
import com.smartportal.module.model.spi.ChatResult;
import com.smartportal.module.report.entity.ReportDO;
import com.smartportal.module.report.entity.ReportTemplateDO;
import com.smartportal.module.report.entity.WorkLogDO;
import com.smartportal.module.report.mapper.ReportMapper;
import com.smartportal.module.report.mapper.ReportTemplateMapper;
import com.smartportal.module.report.mapper.WorkLogMapper;
import com.smartportal.module.portal.entity.TodoDO;
import com.smartportal.module.portal.mapper.TodoMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

/**
 * 周报助手：按日期记录工作内容，选定时间段后交给模型整理成周报；
 * 有 Word 模板时参照模板的结构生成，并沿用模板版式导出。
 */
@Service
@RequiredArgsConstructor
public class ReportService {

    private static final String SCENE_REPORT = "REPORT";
    private static final int TIMEOUT_SECONDS = 180;
    private static final int MAX_TEMPLATE_BYTES = 5 * 1024 * 1024;
    private static final int MAX_LOG_CHARS = 20000;
    private static final DateTimeFormatter CN_DATE = DateTimeFormatter.ofPattern("M月d日", Locale.CHINA);

    private final WorkLogMapper workLogMapper;
    private final TodoMapper todoMapper;
    private final ReportMapper reportMapper;
    private final ReportTemplateMapper templateMapper;
    private final ModelProviderService providerService;
    private final QuotaService quotaService;
    private final UsageLogger usageLogger;
    private final ChatModelClientFactory clientFactory;
    private final DocxKit docx;

    // ---------- 请求与返回 ----------

    public record LogReq(LocalDate workDate, String content) {
    }

    public record GenerateReq(LocalDate startDate, LocalDate endDate, String providerCode, String requirements) {
    }

    public record ContentReq(String title, String content) {
    }

    public record TemplateInfo(Long id, String fileName, long size, List<String> outline, LocalDateTime uploadTime) {
    }

    // ---------- 工作记录 ----------

    public List<WorkLogDO> listLogs(Long userId, LocalDate start, LocalDate end) {
        return workLogMapper.selectList(Wrappers.<WorkLogDO>lambdaQuery()
                .eq(WorkLogDO::getUserId, userId)
                .ge(start != null, WorkLogDO::getWorkDate, start)
                .le(end != null, WorkLogDO::getWorkDate, end)
                .orderByAsc(WorkLogDO::getWorkDate).orderByAsc(WorkLogDO::getId));
    }

    /** 某个月内有记录的日期，用于日历上标记 */
    public List<LocalDate> markedDates(Long userId, LocalDate month) {
        LocalDate start = month.withDayOfMonth(1);
        LocalDate end = start.plusMonths(1).minusDays(1);
        return listLogs(userId, start, end).stream().map(WorkLogDO::getWorkDate).distinct().toList();
    }

    /** 按关键词检索全部工作记录（最近的 50 条） */
    public List<WorkLogDO> searchLogs(Long userId, String keyword) {
        String kw = keyword == null ? "" : keyword.trim();
        if (kw.isEmpty()) {
            return List.of();
        }
        return workLogMapper.selectList(Wrappers.<WorkLogDO>lambdaQuery()
                .eq(WorkLogDO::getUserId, userId)
                .like(WorkLogDO::getContent, kw)
                .orderByDesc(WorkLogDO::getWorkDate).orderByDesc(WorkLogDO::getId)
                .last("limit 50"));
    }

    public WorkLogDO addLog(Long userId, LogReq req) {
        if (req == null || req.workDate() == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "请选择日期");
        }
        String content = requireContent(req.content());
        WorkLogDO log = new WorkLogDO();
        log.setUserId(userId);
        log.setWorkDate(req.workDate());
        log.setContent(content);
        workLogMapper.insert(log);
        return log;
    }

    public WorkLogDO updateLog(Long userId, Long id, LogReq req) {
        WorkLogDO log = ownLog(userId, id);
        log.setContent(requireContent(req == null ? null : req.content()));
        workLogMapper.updateById(log);
        return log;
    }

    public void deleteLog(Long userId, Long id) {
        workLogMapper.deleteById(ownLog(userId, id).getId());
    }

    /**
     * 把时间段内完成的待办写入工作记录（按完成日期归档），返回带入的条数。
     * 已经带入过的待办（包括带入后被删除的记录）不会重复带入。
     */
    @Transactional
    public int importTodos(Long userId, LocalDate start, LocalDate end) {
        if (start == null || end == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "请选择时间段");
        }
        if (end.isBefore(start)) {
            LocalDate t = start;
            start = end;
            end = t;
        }
        List<TodoDO> todos = todoMapper.selectList(
                Wrappers.<TodoDO>lambdaQuery()
                        .eq(TodoDO::getUserId, userId)
                        .eq(TodoDO::getDone, 1)
                        .isNotNull(TodoDO::getDoneTime)
                        .ge(TodoDO::getDoneTime, start.atStartOfDay())
                        .lt(TodoDO::getDoneTime, end.plusDays(1).atStartOfDay())
                        .orderByAsc(TodoDO::getDoneTime));
        int n = 0;
        for (TodoDO t : todos) {
            if (t.getDoneTime() == null || workLogMapper.countBySource(userId, t.getId()) > 0) {
                continue;
            }
            WorkLogDO log = new WorkLogDO();
            log.setUserId(userId);
            log.setWorkDate(t.getDoneTime().toLocalDate());
            log.setContent(t.getContent() == null ? "" : t.getContent());
            log.setSourceId(t.getId());
            workLogMapper.insert(log);
            n++;
        }
        return n;
    }

    private WorkLogDO ownLog(Long userId, Long id) {
        WorkLogDO log = id == null ? null : workLogMapper.selectById(id);
        if (log == null || !userId.equals(log.getUserId())) {
            throw new BusinessException(ErrorCode.REPORT_NOT_FOUND, "工作记录不存在");
        }
        return log;
    }

    private static String requireContent(String content) {
        if (!StringUtils.hasText(content) || content.trim().length() > 2000) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "请输入工作内容（2000 字以内）");
        }
        return content.trim();
    }

    // ---------- Word 模板 ----------

    public TemplateInfo templateInfo(Long userId) {
        ReportTemplateDO t = templateOf(userId);
        return t == null ? null : toInfo(t);
    }

    public TemplateInfo saveTemplate(Long userId, MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BusinessException(ErrorCode.REPORT_FILE_INVALID, "文件为空");
        }
        if (file.getSize() > MAX_TEMPLATE_BYTES) {
            throw new BusinessException(ErrorCode.REPORT_FILE_INVALID, "模板不能超过 5MB");
        }
        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw new BusinessException(ErrorCode.REPORT_FILE_INVALID);
        }
        DocxKit.Template parsed;
        try {
            if (!docx.looksLikeDocx(bytes)) {
                throw new IllegalArgumentException("not docx");
            }
            parsed = docx.read(bytes, file.getOriginalFilename());
        } catch (RuntimeException e) {
            throw new BusinessException(ErrorCode.REPORT_FILE_INVALID);
        }
        String name = StringUtils.hasText(file.getOriginalFilename()) ? file.getOriginalFilename() : "周报模板.docx";
        // 每个用户只保留一份：先删掉旧的
        ReportTemplateDO old = templateOf(userId);
        if (old != null) {
            templateMapper.purge(old.getId());
        }
        ReportTemplateDO t = new ReportTemplateDO();
        t.setUserId(userId);
        t.setFileName(name);
        t.setSize((int) bytes.length);
        t.setOutline(String.join("\n", parsed.outline()));
        t.setContent(bytes);
        templateMapper.insert(t);
        return toInfo(t);
    }

    public void deleteTemplate(Long userId) {
        ReportTemplateDO t = templateOf(userId);
        if (t == null) {
            return;
        }
        templateMapper.purge(t.getId());
    }

    private ReportTemplateDO templateOf(Long userId) {
        return templateMapper.selectOne(Wrappers.<ReportTemplateDO>lambdaQuery()
                .eq(ReportTemplateDO::getUserId, userId).orderByDesc(ReportTemplateDO::getId).last("limit 1"));
    }

    private TemplateInfo toInfo(ReportTemplateDO t) {
        List<String> outline = StringUtils.hasText(t.getOutline()) ? List.of(t.getOutline().split("\n")) : List.of();
        return new TemplateInfo(t.getId(), t.getFileName(), t.getSize() == null ? 0 : t.getSize(), outline, t.getCreateTime());
    }

    // ---------- 生成周报 ----------

    public ReportDO generate(Long userId, GenerateReq req) {
        if (req == null || req.startDate() == null || req.endDate() == null || req.endDate().isBefore(req.startDate())) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "请选择正确的时间段");
        }
        if (req.startDate().plusDays(93).isBefore(req.endDate())) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "一次最多汇总 92 天的工作记录");
        }
        if (req.endDate().isAfter(LocalDate.now())) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "结束日期不能晚于今天");
        }
        List<WorkLogDO> logs = listLogs(userId, req.startDate(), req.endDate());
        if (logs.isEmpty()) {
            throw new BusinessException(ErrorCode.REPORT_NO_LOGS);
        }
        ReportTemplateDO template = templateOf(userId);
        String requirements = StringUtils.hasText(req.requirements()) ? req.requirements().trim() : "";

        Draft draft = callModel(userId, req.providerCode(), req, logs, template, requirements);
        String title = titleOf(draft.markdown(), req.startDate(), req.endDate());

        ReportDO report = new ReportDO();
        report.setUserId(userId);
        report.setTitle(title);
        report.setStartDate(req.startDate());
        report.setEndDate(req.endDate());
        report.setProviderCode(draft.provider().getCode());
        report.setProviderName(draft.provider().getName());
        report.setTemplateName(template == null ? null : template.getFileName());
        report.setRequirements(requirements.isEmpty() ? null : requirements);
        report.setLogCount(logs.size());
        report.setContent(draft.markdown());
        reportMapper.insert(report);
        return report;
    }

    /** 生成结果与实际使用的模型 */
    private record Draft(String markdown, ModelProviderDO provider) {
    }

    /** 调用模型生成 Markdown 周报：主模型失败时切换备用模型 */
    private Draft callModel(Long userId, String providerCode, GenerateReq req, List<WorkLogDO> logs,
                           ReportTemplateDO template, String requirements) {
        ModelProviderDO primary = providerService.resolve(providerCode);
        ModelProviderDO used = primary;
        String prompt = promptOf(req, logs, template, requirements);
        BusinessException last = null;
        for (int attempt = 0; attempt < 2; attempt++) {
            if (attempt == 1) {
                used = providerService.fallbackOf(primary);
                if (used == null) {
                    break;
                }
            }
            quotaService.assertAllowed(used);
            ModelProviderDO p = ModelProviderService.withTimeout(used, TIMEOUT_SECONDS);
            long start = System.currentTimeMillis();
            try {
                ChatResult r = clientFactory.get(p.getType()).chat(p, new ChatRequest(
                        List.of(ChatMessage.system(SYSTEM_PROMPT), ChatMessage.user(prompt)), 0.5, 4000));
                String out = tidy(r.content());
                if (out.length() < 20) {
                    throw new BusinessException(ErrorCode.MODEL_CALL_FAILED, "模型没有生成有效内容，请重试");
                }
                usageLogger.log(userId, p, r.promptTokens(), r.completionTokens(), prompt, out,
                        System.currentTimeMillis() - start, true, null, SCENE_REPORT);
                return new Draft(out, used);
            } catch (BusinessException e) {
                usageLogger.log(userId, p, null, null, prompt, "", System.currentTimeMillis() - start, false,
                        e.getMessage(), SCENE_REPORT);
                last = e;
            }
        }
        throw last != null ? last : new BusinessException(ErrorCode.MODEL_CALL_FAILED, "生成失败，请重试");
    }

    private static final String SYSTEM_PROMPT = """
            你是一位资深职场写作助手，擅长把零散的工作记录整理成结构清晰、重点突出的周报。
            写作要求：
            1. 只使用「工作记录」中出现的事实，不要虚构数据、成果或没有记录的工作；可以合并同类事项、润色表达。
            2. 表达以结果为导向：先说做了什么，再说结果或进展；用词专业、简洁，不堆砌套话；不使用“我”这个称呼。
            3. 记录中没有量化数据时不要编造数字；需要量化处保留原记录中的说法。
            4. 篇幅与素材量相匹配，一般 400～800 字；记录很少时相应写短，不要注水。
            5. 使用 Markdown：一级标题写周报标题，二级标题写各部分名称，正文用短段落或列表。
            6. 只输出周报正文，不要代码块，不要“以下是周报”之类的说明。
            """;

    private String promptOf(GenerateReq req, List<WorkLogDO> logs, ReportTemplateDO template, String requirements) {
        StringBuilder sb = new StringBuilder();
        sb.append("请把下面这段时间的工作记录整理成周报。\n\n");
        sb.append("时间段：").append(req.startDate()).append(" 至 ").append(req.endDate()).append("，共 ")
                .append(logs.size()).append(" 条记录。\n\n");
        if (template != null && StringUtils.hasText(template.getOutline())) {
            sb.append("参考格式：下面是公司周报模板的文字大纲，【】内标注的是段落样式。请沿用模板的标题层级、栏目名称和顺序来组织周报；")
                    .append("模板中的栏目如果没有对应的记录，写“无”。\n<模板大纲>\n")
                    .append(template.getOutline()).append("\n</模板大纲>\n\n");
        } else {
            sb.append("结构建议：一级标题为周报标题，二级标题包括「本周工作」（按主题归并为 3～6 条，每条写清做了什么和结果）、")
                    .append("「问题与风险」「下周计划」「需协调事项」；没有素材的部分直接省略，下周计划只写记录中明确的后续事项。\n\n");
        }
        sb.append("<工作记录>\n");
        String[] weekdays = {"一", "二", "三", "四", "五", "六", "日"};
        LocalDate current = null;
        int chars = 0;
        for (WorkLogDO log : logs) {
            if (chars > MAX_LOG_CHARS) {
                sb.append("（其余记录略）\n");
                break;
            }
            if (!log.getWorkDate().equals(current)) {
                current = log.getWorkDate();
                sb.append(current).append("（周").append(weekdays[current.getDayOfWeek().getValue() - 1]).append("）\n");
            }
            sb.append("- ").append(log.getContent().replace('\n', ' ')).append('\n');
            chars += log.getContent().length();
        }
        sb.append("</工作记录>\n");
        if (!requirements.isEmpty()) {
            sb.append("\n补充要求：").append(requirements).append('\n');
        }
        return sb.toString();
    }

    /** 去掉模型可能带上的代码块标记 */
    static String tidy(String s) {
        String t = s == null ? "" : s.trim();
        if (t.startsWith("```")) {
            int nl = t.indexOf('\n');
            t = nl < 0 ? "" : t.substring(nl + 1);
            int end = t.lastIndexOf("```");
            if (end >= 0) {
                t = t.substring(0, end);
            }
        }
        return t.trim();
    }

    static String titleOf(String markdown, LocalDate start, LocalDate end) {
        for (String line : markdown.split("\n")) {
            String l = line.strip();
            if (l.startsWith("# ")) {
                String t = l.substring(2).replace("#", "").strip();
                if (!t.isEmpty()) {
                    return t.length() > 100 ? t.substring(0, 100) : t;
                }
            }
        }
        return "工作周报（" + start.format(CN_DATE) + "—" + end.format(CN_DATE) + "）";
    }

    // ---------- 周报 ----------

    public List<ReportDO> list(Long userId) {
        return reportMapper.selectList(Wrappers.<ReportDO>lambdaQuery()
                .eq(ReportDO::getUserId, userId).orderByDesc(ReportDO::getStartDate).orderByDesc(ReportDO::getId));
    }

    public ReportDO get(Long userId, Long id) {
        return ownReport(userId, id);
    }

    /** 保存用户在预览中的修改 */
    public ReportDO update(Long userId, Long id, ContentReq req) {
        ReportDO r = ownReport(userId, id);
        String content = req == null ? null : req.content();
        if (!StringUtils.hasText(content)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "周报内容不能为空");
        }
        r.setContent(content.trim());
        if (StringUtils.hasText(req.title())) {
            r.setTitle(req.title().trim());
        }
        reportMapper.updateById(r);
        return r;
    }

    public void delete(Long userId, Long id) {
        reportMapper.deleteById(ownReport(userId, id).getId());
    }

    private ReportDO ownReport(Long userId, Long id) {
        ReportDO r = id == null ? null : reportMapper.selectById(id);
        if (r == null || !userId.equals(r.getUserId())) {
            throw new BusinessException(ErrorCode.REPORT_NOT_FOUND);
        }
        return r;
    }

    /** 导出为 Word：有模板时沿用模板版式 */
    public byte[] exportDocx(Long userId, Long id) {
        ReportDO r = ownReport(userId, id);
        DocxKit.Template template = null;
        ReportTemplateDO t = templateOf(userId);
        if (t != null && t.getContent() != null && t.getContent().length > 0) {
            template = docx.read(t.getContent(), t.getFileName());
        }
        String markdown = StringUtils.hasText(r.getContent()) ? r.getContent() : r.getTitle();
        // 正文没有标题时补上，保证导出的文档有标题
        if (markdown.lines().noneMatch(l -> l.strip().startsWith("# "))) {
            markdown = "# " + r.getTitle() + "\n\n" + markdown;
        }
        return docx.build(markdown, template);
    }
}
