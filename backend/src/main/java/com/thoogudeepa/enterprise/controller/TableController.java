package com.thoogudeepa.enterprise.controller;

import com.thoogudeepa.enterprise.dto.TableDtos;
import com.thoogudeepa.enterprise.service.TableService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/tables")
public class TableController {

    private final TableService tableService;

    public TableController(TableService tableService) {
        this.tableService = tableService;
    }

    @GetMapping
    public List<TableDtos.TableView> getAllTables() {
        return tableService.getAllTables();
    }

    @PostMapping("/seat")
    public Map<String, Object> seat(@Valid @RequestBody TableDtos.SeatGuestsRequest req) {
        return tableService.seatGuests(req);
    }

    @PostMapping("/vacate")
    public Map<String, Object> vacate(@Valid @RequestBody TableDtos.VacateRequest req) {
        return tableService.vacate(req);
    }

    @PostMapping("/merge")
    public Map<String, Object> merge(@Valid @RequestBody TableDtos.MergeTablesRequest req) {
        return tableService.mergeTables(req);
    }

    @PostMapping("/unmerge")
    public Map<String, Object> unmerge(@Valid @RequestBody TableDtos.UnmergeTableRequest req) {
        return tableService.unmergeTable(req);
    }

    @PostMapping("/chairs/merge")
    public Map<String, Object> mergeChairs(@Valid @RequestBody TableDtos.MergeChairsRequest req) {
        return tableService.mergeChairs(req);
    }
}
