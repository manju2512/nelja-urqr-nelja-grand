package com.thoogudeepa.enterprise.controller;

import com.thoogudeepa.enterprise.domain.entity.*;
import com.thoogudeepa.enterprise.dto.ManagerDtos;
import com.thoogudeepa.enterprise.security.AuthenticatedUser;
import com.thoogudeepa.enterprise.service.ManagerService;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.List;

@RestController
@RequestMapping("/api/v1/manager")
public class ManagerController {

    private final ManagerService managerService;

    public ManagerController(ManagerService managerService) {
        this.managerService = managerService;
    }

    // M1 & M13: Shifts, Float, Till
    @GetMapping("/shift")
    public ShiftRecord getActiveShift() {
        return managerService.getActiveShift();
    }

    @PutMapping("/shift/float")
    public ShiftRecord updateFloat(@Valid @RequestBody ManagerDtos.UpdateFloatRequest req) {
        return managerService.updateOpeningFloat(req.openingFloat());
    }

    @PutMapping("/shift/counter-lock")
    public ShiftRecord toggleCounterLock(@RequestBody ManagerDtos.ToggleCounterLockRequest req) {
        return managerService.toggleCounterLock(req.locked());
    }

    @GetMapping("/till")
    public ManagerDtos.CashTillSummary getCashTill() {
        return managerService.getCashTillSummary();
    }

    // M6: Waiting Queue
    @GetMapping("/queue")
    public List<WaitingQueueToken> getQueue() {
        return managerService.getWaitingQueue();
    }

    @PostMapping("/queue")
    public WaitingQueueToken addQueue(@Valid @RequestBody ManagerDtos.CreateQueueTokenRequest req) {
        return managerService.addQueueToken(req);
    }

    @PostMapping("/queue/{tokenId}/seat")
    public WaitingQueueToken seatQueue(@PathVariable String tokenId,
                                       @RequestBody(required = false) ManagerDtos.SeatQueueTokenRequest req) {
        return managerService.seatQueueToken(tokenId, req != null ? req.tableNumber() : null);
    }

    @DeleteMapping("/queue/{tokenId}")
    public WaitingQueueToken cancelQueue(@PathVariable String tokenId) {
        return managerService.cancelQueueToken(tokenId);
    }

    // M7, M9, M14: Staff Roster, Cash Handover & Tips
    @GetMapping("/staff")
    public List<StaffMember> getStaff() {
        return managerService.getStaffRoster();
    }

    @PostMapping("/staff/cash-handover")
    public StaffMember cashHandover(@Valid @RequestBody ManagerDtos.CashHandoverRequest req) {
        return managerService.recordCashHandover(req);
    }

    @PostMapping("/staff/pay-tip")
    public StaffMember payTip(@Valid @RequestBody ManagerDtos.PayTipRequest req) {
        return managerService.payStaffTip(req);
    }

    // M10 & M12: Promos
    @GetMapping("/promos")
    public List<PromoOffer> getPromos() {
        return managerService.getPromos();
    }

    @PostMapping("/promos")
    public PromoOffer createPromo(@Valid @RequestBody ManagerDtos.CreatePromoRequest req) {
        return managerService.createPromo(req);
    }

    @PatchMapping("/promos/{promoId}/toggle")
    public PromoOffer togglePromo(@PathVariable String promoId) {
        return managerService.togglePromo(promoId);
    }

    // M13: Petty Expenses
    @GetMapping("/expenses")
    public List<PettyExpense> getExpenses() {
        return managerService.getPettyExpenses();
    }

    @PostMapping("/expenses")
    public PettyExpense addExpense(@Valid @RequestBody ManagerDtos.CreatePettyExpenseRequest req,
                                   @AuthenticationPrincipal AuthenticatedUser user) {
        return managerService.addPettyExpense(req, user != null ? user.name() : "Manager");
    }

    // M11: Real Sales Report
    @GetMapping("/reports/sales")
    public ManagerDtos.SalesReportResponse salesReport(
            @RequestParam(defaultValue = "TODAY") String period,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to) {
        Instant fromInst = from != null && !from.isBlank() ? Instant.parse(from) : null;
        Instant toInst = to != null && !to.isBlank() ? Instant.parse(to) : null;
        return managerService.getSalesReport(period, fromInst, toInst);
    }

    // M15: Hardware & Printer Health
    @GetMapping("/hardware")
    public List<HardwareDevice> getHardware() {
        return managerService.getHardwareDevices();
    }

    @PostMapping("/hardware/{deviceId}/ping")
    public HardwareDevice pingHardware(@PathVariable String deviceId) {
        return managerService.pingHardwareDevice(deviceId);
    }
}
