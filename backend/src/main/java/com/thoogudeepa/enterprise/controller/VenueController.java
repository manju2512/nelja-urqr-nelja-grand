package com.thoogudeepa.enterprise.controller;

import com.thoogudeepa.enterprise.config.AppProperties;
import com.thoogudeepa.enterprise.domain.entity.DiningTable;
import com.thoogudeepa.enterprise.domain.entity.TableSeat;
import com.thoogudeepa.enterprise.domain.enums.SeatStatus;
import com.thoogudeepa.enterprise.domain.enums.TableStatus;
import com.thoogudeepa.enterprise.exception.BusinessException;
import com.thoogudeepa.enterprise.repository.*;
import com.thoogudeepa.enterprise.service.DeviceFingerprintCacheService;
import com.thoogudeepa.enterprise.service.MenuService;
import com.thoogudeepa.enterprise.service.RealtimeEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/venue")
public class VenueController {

    private final AppProperties properties;
    private final PaymentRepository paymentRepo;
    private final OrderItemRepository orderItemRepo;
    private final KdsTicketRepository ticketRepo;
    private final OrderRepository orderRepo;
    private final ServicePingRepository pingRepo;
    private final SettlementSessionRepository settlementRepo;
    private final DiningSessionRepository sessionRepo;
    private final DiningTableRepository tableRepo;
    private final TableSeatRepository seatRepo;
    private final JournalLineRepository journalLineRepo;
    private final JournalEntryRepository journalEntryRepo;
    private final OutboxEventRepository outboxRepo;
    private final DeviceFingerprintCacheService fingerprintCache;
    private final MenuService menuService;
    private final RealtimeEventPublisher eventPublisher;

    public VenueController(AppProperties properties, PaymentRepository paymentRepo,
                           OrderItemRepository orderItemRepo, KdsTicketRepository ticketRepo,
                           OrderRepository orderRepo, ServicePingRepository pingRepo,
                           SettlementSessionRepository settlementRepo, DiningSessionRepository sessionRepo, DiningTableRepository tableRepo,
                           TableSeatRepository seatRepo, JournalLineRepository journalLineRepo, JournalEntryRepository journalEntryRepo, OutboxEventRepository outboxRepo, DeviceFingerprintCacheService fingerprintCache, MenuService menuService, RealtimeEventPublisher eventPublisher) {
        this.properties = properties;
        this.paymentRepo = paymentRepo;
        this.orderItemRepo = orderItemRepo;
        this.ticketRepo = ticketRepo;
        this.orderRepo = orderRepo;
        this.pingRepo = pingRepo;
        this.settlementRepo = settlementRepo;
        this.sessionRepo = sessionRepo;
        this.tableRepo = tableRepo;
        this.seatRepo = seatRepo;
        this.journalLineRepo = journalLineRepo;
        this.journalEntryRepo = journalEntryRepo;
        this.outboxRepo = outboxRepo;
        this.fingerprintCache = fingerprintCache;
        this.menuService = menuService;
        this.eventPublisher = eventPublisher;
    }

    // POST only (never GET!) and gated behind ROLE_ADMIN + app.venue-reset-enabled=true
    @PostMapping("/reset")
    @Transactional
    public Map<String, Object> resetVenue() {
        if (!properties.isVenueResetEnabled()) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "RESET_DISABLED",
                    "Venue reset is disabled in production mode");
        }
        journalLineRepo.deleteAll();
        journalEntryRepo.deleteAll();
        outboxRepo.deleteAll();
        paymentRepo.deleteAll();
        orderItemRepo.deleteAll();
        ticketRepo.deleteAll();
        orderRepo.deleteAll();
        pingRepo.deleteAll();
        settlementRepo.deleteAll();
        sessionRepo.deleteAll();

        for (TableSeat seat : seatRepo.findAll()) {
            seat.setStatus(SeatStatus.VACANT);
            seat.setActiveOrderId(null);
            seat.setActiveSessionId(null);
            seat.setDeviceToken(null);
            seat.setMergedGroupKey(null);
            seatRepo.save(seat);
        }
        for (DiningTable table : tableRepo.findAll()) {
            table.setStatus(TableStatus.VACANT);
            table.setGuestCount(0);
            table.setCurrentBill(BigDecimal.ZERO);
            table.setKotCount(0);
            table.setSeatedTime(null);
            table.setMergeGroupId(null);
            table.setMergeConfirmed(false);
            table.setRemovedChairsJson("[]");
            tableRepo.save(table);
        }

        fingerprintCache.evictAll();
        menuService.evictCache();
        eventPublisher.broadcastAll("VENUE_CLEAN_RESET", null, null, Map.of("timestamp", Instant.now().toString()));
        return Map.of("success", true, "message", "Venue state reset cleanly", "timestamp", Instant.now().toString());
    }
}
