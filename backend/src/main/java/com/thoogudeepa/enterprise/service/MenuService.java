package com.thoogudeepa.enterprise.service;

import com.thoogudeepa.enterprise.domain.entity.MenuItem;
import com.thoogudeepa.enterprise.dto.KdsDtos;
import com.thoogudeepa.enterprise.exception.BusinessException;
import com.thoogudeepa.enterprise.repository.MenuItemRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

@Service
public class MenuService {

    private final MenuItemRepository menuRepo;
    private final RealtimeEventPublisher eventPublisher;
    private volatile List<MenuItem> menuCache;

    public MenuService(MenuItemRepository menuRepo, RealtimeEventPublisher eventPublisher) {
        this.menuRepo = menuRepo;
        this.eventPublisher = eventPublisher;
    }

    public List<MenuItem> getAllMenuItems() {
        List<MenuItem> cached = this.menuCache;
        if (cached != null) {
            return cached;
        }
        List<MenuItem> loaded = List.copyOf(menuRepo.findAllByOrderByIdAsc());
        this.menuCache = loaded;
        return loaded;
    }

    public void evictCache() {
        this.menuCache = null;
    }

    @Transactional
    public MenuItem toggle86OrDelay(KdsDtos.Toggle86Request req) {
        MenuItem item = menuRepo.findById(req.itemId())
                .or(() -> menuRepo.findByNameIgnoreCase(req.itemId()))
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "MENU_ITEM_NOT_FOUND",
                        "Menu item not found: " + req.itemId()));

        if (req.is86() != null) {
            item.set86(req.is86());
        } else if (req.prepDelayMinutes() == null) {
            item.set86(!item.is86());
        }

        if (req.prepDelayMinutes() != null) {
            item.setPrepDelayMinutes(Math.max(0, req.prepDelayMinutes()));
        }

        MenuItem saved = menuRepo.save(item);
        this.menuCache = null;
        eventPublisher.broadcastAll("MENU_86_UPDATED", null, null, Map.of(
                "itemId", saved.getId(),
                "name", saved.getName(),
                "is86", saved.is86(),
                "prepDelayMinutes", saved.getPrepDelayMinutes()
        ));
        return saved;
    }
}
