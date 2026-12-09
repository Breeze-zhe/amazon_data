package com.amazondata.daydata.controller;

import com.amazondata.common.BizException;
import com.amazondata.common.Result;
import com.amazondata.daydata.dto.DayDataPage;
import com.amazondata.daydata.dto.DayTrend;
import com.amazondata.daydata.service.DayDataService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "日数据跟进", description = "asin_day_data 的只读展示：按日期对比前一天打标签，受数据范围限制")
@RestController
@RequestMapping("/api/day-data")
public class DayDataController {

    private final DayDataService service;

    public DayDataController(DayDataService service) {
        this.service = service;
    }

    @Operation(summary = "日数据分页（未传 date 时展示库里最新一天）")
    @GetMapping
    public Result<DayDataPage> page(@RequestParam(defaultValue = "1") int page,
                                    @RequestParam(name = "page_size", defaultValue = "50") int pageSize,
                                    @RequestParam(defaultValue = "") String search,
                                    @RequestParam(defaultValue = "") String operation,
                                    @RequestParam(defaultValue = "") String date,
                                    @RequestParam(defaultValue = "all") String metric) {
        return Result.ok(service.page(page, pageSize, search, operation, date, metric));
    }

    @Operation(summary = "单商品近 7 天趋势")
    @GetMapping("/trend")
    public Result<DayTrend> trend(@RequestParam(name = "data_id", defaultValue = "") String dataId,
                                  @RequestParam(name = "end_date", defaultValue = "") String endDate) {
        long id;
        try {
            id = Long.parseLong(dataId.trim());
        } catch (NumberFormatException ex) {
            throw BizException.badRequest("data_id 必填且必须是数字");
        }
        return Result.ok(service.trend(id, endDate));
    }
}