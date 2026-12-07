package com.evently.app;

import com.evently.core.ui.Refreshable;

import java.awt.CardLayout;
import java.awt.Component;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import javax.swing.JPanel;

/** Centralized switching between the permanent application pages. */
public final class NavigationManager {
    public enum Page {
        DASHBOARD,
        EVENTS,
        PARTICIPANTS,
        CALENDAR
    }

    private final CardLayout cardLayout;
    private final JPanel content;
    private final Map<Page, Component> pages = new ConcurrentHashMap<>();
    private Page activePage = Page.DASHBOARD;
    private Sidebar sidebar;

    public NavigationManager(CardLayout cardLayout, JPanel content) {
        this.cardLayout = cardLayout;
        this.content = content;
    }

    public void setSidebar(Sidebar sidebar) {
        this.sidebar = sidebar;
    }

    public void register(Page page, Component panel) {
        if (pages.putIfAbsent(page, panel) == null) {
            content.add(panel, page.name());
        }
    }

    public void navigate(Page page) {
        Component panel = pages.get(page);
        if (panel == null) {
            return;
        }
        activePage = page;
        cardLayout.show(content, page.name());
        if (sidebar != null) {
            sidebar.setActivePage(page);
        }
    }

    public void refreshCurrentPage() {
        Component panel = pages.get(activePage);
        if (panel instanceof Refreshable refreshable) {
            refreshable.refreshData();
        }
    }

    public Page getActivePage() {
        return activePage;
    }
}
