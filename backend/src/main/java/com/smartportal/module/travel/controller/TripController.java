package com.smartportal.module.travel.controller;

import com.smartportal.common.R;
import com.smartportal.module.travel.entity.TripDO;
import com.smartportal.module.travel.service.TripService;
import com.smartportal.module.travel.service.TripService.Stats;
import com.smartportal.module.travel.service.TripService.TripReq;
import com.smartportal.module.travel.service.TripService.TripView;
import com.smartportal.security.UserContextHolder;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;

@Tag(name = "出差助手")
@RestController
@RequestMapping("/api/trip")
@RequiredArgsConstructor
public class TripController {

    private final TripService tripService;

    @Operation(summary = "某段时间内的出差记录（与时间段有交集的出差）")
    @GetMapping("/list")
    public R<List<TripDO>> list(@RequestParam(required = false) String start, @RequestParam(required = false) String end,
                                @RequestParam(required = false) String keyword) {
        return R.ok(tripService.list(UserContextHolder.getUserId(), date(start), date(end), keyword));
    }

    @Operation(summary = "某段时间内的出差统计")
    @GetMapping("/stats")
    public R<Stats> stats(@RequestParam String start, @RequestParam String end) {
        return R.ok(tripService.stats(UserContextHolder.getUserId(), date(start), date(end)));
    }

    @Operation(summary = "导出某段时间内的出差记录（CSV）")
    @GetMapping("/export")
    public ResponseEntity<ByteArrayResource> export(@RequestParam String start, @RequestParam String end,
                                                   HttpServletRequest request) {
        TripService.CsvFile file = tripService.exportCsv(UserContextHolder.getUserId(), date(start), date(end));
        // 文件名用 RFC 5987 编码，保证中文在各浏览器中正常显示
        String encoded = URLEncoder.encode(file.name(), StandardCharsets.UTF_8).replace("+", "%20");
        ContentDisposition disposition = ContentDisposition.parse("attachment; filename=\"trips.csv\"; filename*=UTF-8''" + encoded);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .contentType(MediaType.parseMediaType("text/csv;charset=UTF-8"))
                .contentLength(file.bytes().length)
                .body(new ByteArrayResource(file.bytes()));
    }

    @Operation(summary = "记一次出差，返回记录以及与它日期重叠的其他出差")
    @PostMapping
    public R<TripView> add(@RequestBody TripReq req) {
        return R.ok(tripService.add(UserContextHolder.getUserId(), req));
    }

    @Operation(summary = "修改出差记录")
    @PutMapping("/{id}")
    public R<TripView> update(@PathVariable Long id, @RequestBody TripReq req) {
        return R.ok(tripService.update(UserContextHolder.getUserId(), id, req));
    }

    @Operation(summary = "删除出差记录")
    @DeleteMapping("/{id}")
    public R<Void> delete(@PathVariable Long id) {
        tripService.delete(UserContextHolder.getUserId(), id);
        return R.ok(null);
    }

    private static LocalDate date(String s) {
        if (s == null || s.isBlank()) {
            return null;
        }
        try {
            return LocalDate.parse(s.trim());
        } catch (DateTimeParseException e) {
            return null;
        }
    }
}
