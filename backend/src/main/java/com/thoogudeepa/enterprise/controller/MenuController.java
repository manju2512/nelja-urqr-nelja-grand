package com.thoogudeepa.enterprise.controller;

import com.thoogudeepa.enterprise.domain.entity.MenuItem;
import com.thoogudeepa.enterprise.dto.KdsDtos;
import com.thoogudeepa.enterprise.service.MenuService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1")
public class MenuController {

    private final MenuService menuService;

    public MenuController(MenuService menuService) {
        this.menuService = menuService;
    }

    @GetMapping("/menu")
    public List<MenuItem> getMenu() {
        return menuService.getAllMenuItems();
    }

    @PostMapping("/kds/toggle-86")
    public Map<String, Object> toggle86(@Valid @RequestBody KdsDtos.Toggle86Request req) {
        MenuItem updated = menuService.toggle86OrDelay(req);
        return Map.of("success", true, "item", updated);
    }
}
