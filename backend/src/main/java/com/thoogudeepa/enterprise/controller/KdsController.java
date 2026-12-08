package com.thoogudeepa.enterprise.controller;

import com.thoogudeepa.enterprise.dto.KdsDtos;
import com.thoogudeepa.enterprise.security.AuthenticatedUser;
import com.thoogudeepa.enterprise.service.KdsService;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/kds")
public class KdsController {

    private final KdsService kdsService;

    public KdsController(KdsService kdsService) {
        this.kdsService = kdsService;
    }

    @GetMapping("/tickets")
    public List<KdsDtos.KdsTicketView> getTickets(
            @RequestParam(required = false) String tableNumber,
            @AuthenticationPrincipal AuthenticatedUser user) {
        String effectiveTable = (user != null && !user.isStaff()) ? user.tableNumber() : tableNumber;
        return kdsService.getActiveTickets(effectiveTable);
    }

    @PostMapping("/bump-item")
    public Map<String, Object> bumpItem(@Valid @RequestBody KdsDtos.BumpItemRequest req) {
        return kdsService.bumpItem(req);
    }

    @PostMapping("/bump-items-batch")
    public Map<String, Object> bumpItemsBatch(@Valid @RequestBody KdsDtos.BatchBumpItemsRequest req) {
        return kdsService.bumpItemsBatch(req);
    }

    @PostMapping("/bump-table")
    public Map<String, Object> bumpTable(@Valid @RequestBody KdsDtos.BumpTableRequest req) {
        return kdsService.bumpTableTicket(req);
    }
}
