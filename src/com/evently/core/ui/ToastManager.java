package com.evently.core.ui;

import com.formdev.flatlaf.extras.FlatSVGIcon;
import com.formdev.flatlaf.util.UIScale;

import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JWindow;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.UIManager;
import java.awt.AlphaComposite;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Point;
import java.awt.RenderingHints;
import java.awt.Window;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.logging.Logger;

/**
 * Manages toast notifications that appear near the bottom-right corner of a parent window.
 * Supports multiple stacked notifications with slide-in/fade-in animations and auto-dismissal.
 */
public final class ToastManager {
    private static final Logger LOGGER = Logger.getLogger(ToastManager.class.getName());

    private static final int TOAST_WIDTH = 320;
    private static final int TOAST_HEIGHT = 60;
    private static final int MARGIN = 16;
    private static final int SPACING = 8;
    private static final int ANIMATION_DURATION = 200;
    private static final int DISPLAY_DURATION = 3000;
    private static final int ANIMATION_STEPS = 20;

    private static final ConcurrentMap<Window, ToastContainer> CONTAINERS = new ConcurrentHashMap<>();

    private ToastManager() {
    }

    /**
     * Shows a toast notification.
     *
     * @param parent the parent window (can be null, in which case the toast centers on screen)
     * @param type   the type of toast
     * @param message the message to display
     */
    public static void show(Window parent, ToastType type, String message) {
        SwingUtilities.invokeLater(() -> {
            ToastContainer container = CONTAINERS.computeIfAbsent(parent, ToastContainer::new);
            container.addToast(type, message);
        });
    }

    /**
     * Toast notification types.
     */
    public enum ToastType {
        SUCCESS,
        ERROR,
        WARNING,
        INFO
    }

    /**
     * Container that manages a stack of toasts for a specific parent window.
     */
    private static class ToastContainer {
        private final Window parent;
        private final List<ToastWindow> toasts = new ArrayList<>();
        private final Object layoutLock = new Object();

        ToastContainer(Window parent) {
            this.parent = parent;
            if (parent != null) {
                parent.addComponentListener(new ComponentAdapter() {
                    @Override
                    public void componentResized(ComponentEvent e) {
                        repositionToasts();
                    }

                    @Override
                    public void componentMoved(ComponentEvent e) {
                        repositionToasts();
                    }
                });
            }
        }

        Window getParent() {
            return parent;
        }

        void addToast(ToastType type, String message) {
            synchronized (layoutLock) {
                ToastWindow toast = new ToastWindow(this, type, message);
                toasts.add(0, toast); // Add to front (top of stack)
                toast.setVisible(true);
                repositionToasts();
                toast.startAnimation();
            }
        }

        void removeToast(ToastWindow toast) {
            synchronized (layoutLock) {
                toasts.remove(toast);
                repositionToasts();
            }
        }

        private void repositionToasts() {
            if (parent == null) {
                // Center on screen for null parent
                Point screenCenter = getScreenCenter();
                for (int i = 0; i < toasts.size(); i++) {
                    ToastWindow toast = toasts.get(i);
                    int x = screenCenter.x - TOAST_WIDTH / 2;
                    int y = screenCenter.y - (toasts.size() * (TOAST_HEIGHT + SPACING)) / 2 + i * (TOAST_HEIGHT + SPACING);
                    toast.setLocation(x, y);
                }
            } else if (!parent.isShowing()) {
                Point screenCenter = getScreenCenter();
                for (int i = 0; i < toasts.size(); i++) {
                    ToastWindow toast = toasts.get(i);
                    int x = screenCenter.x - TOAST_WIDTH / 2;
                    int y = screenCenter.y - (toasts.size() * (TOAST_HEIGHT + SPACING)) / 2
                            + i * (TOAST_HEIGHT + SPACING);
                    toast.setLocation(x, y);
                }
            } else {
                // Bottom-right of parent window
                Point parentLocation = parent.getLocationOnScreen();
                Dimension parentSize = parent.getSize();
                int baseX = parentLocation.x + parentSize.width - TOAST_WIDTH - MARGIN;
                int baseY = parentLocation.y + parentSize.height - MARGIN;

                for (int i = 0; i < toasts.size(); i++) {
                    ToastWindow toast = toasts.get(i);
                    int x = baseX;
                    int y = baseY - (i + 1) * (TOAST_HEIGHT + SPACING);
                    toast.setLocation(x, y);
                }
            }
        }

        private Point getScreenCenter() {
            java.awt.GraphicsEnvironment ge = java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment();
            java.awt.GraphicsDevice gd = ge.getDefaultScreenDevice();
            java.awt.Rectangle bounds = gd.getDefaultConfiguration().getBounds();
            return new Point(bounds.x + bounds.width / 2, bounds.y + bounds.height / 2);
        }
    }

    /**
     * Individual toast window with animation support.
     */
    private static class ToastWindow extends JWindow {
        private final ToastType type;
        private final String message;
        private final Timer displayTimer;
        private final ToastContainer container;
        private float animationProgress = 0f;
        private boolean animatingIn = true;
        private boolean dismissing = false;
        private Timer animationTimer;

        ToastWindow(ToastContainer container, ToastType type, String message) {
            super(container.getParent());
            this.container = container;
            this.type = type;
            this.message = message;

            setLayout(new BorderLayout());
            setBackground(new Color(0, 0, 0, 0)); // Transparent for custom painting
            setSize(TOAST_WIDTH, TOAST_HEIGHT);
            setAlwaysOnTop(true);
            setFocusableWindowState(false);

            JPanel content = new ToastPanel();
            content.setOpaque(false);
            add(content, BorderLayout.CENTER);

            // Display timer - auto dismiss after DISPLAY_DURATION
            displayTimer = new Timer(DISPLAY_DURATION, e -> startDismissAnimation());
            displayTimer.setRepeats(false);

            // Animation timer for slide/fade
            this.animationTimer = new Timer(ANIMATION_DURATION / ANIMATION_STEPS, e -> {
                if (animatingIn) {
                    animationProgress += 1f / ANIMATION_STEPS;
                    if (animationProgress >= 1f) {
                        animationProgress = 1f;
                        animationTimer.stop();
                        displayTimer.start();
                    }
                } else {
                    animationProgress -= 1f / ANIMATION_STEPS;
                    if (animationProgress <= 0f) {
                        animationProgress = 0f;
                        animationTimer.stop();
                        dispose();
                        container.removeToast(this);
                    }
                }
                repaint();
            });
            this.animationTimer.setRepeats(true);
        }

        void startAnimation() {
            animationTimer.start();
        }

        private void startDismissAnimation() {
            displayTimer.stop();
            dismissing = true;
            animatingIn = false;
            if (animationTimer != null) {
                animationTimer.start();
            }
        }

        @Override
        public void paint(Graphics g) {
            Graphics2D g2d = (Graphics2D) g.create();
            g2d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2d.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, animationProgress));
            super.paint(g2d);
            g2d.dispose();
        }

        /**
         * Custom panel for toast content with rounded background and icon.
         */
        private class ToastPanel extends JPanel {
            ToastPanel() {
                setLayout(new GridBagLayout());
                setOpaque(false);

                GridBagConstraints gbc = new GridBagConstraints();
                gbc.insets = new Insets(10, 14, 10, 14);
                gbc.fill = GridBagConstraints.HORIZONTAL;
                gbc.weightx = 1.0;

                // Icon
                Optional<javax.swing.Icon> iconOpt = Icons.get(getIconFilename());
                if (iconOpt.isPresent()) {
                    JLabel iconLabel = new JLabel(iconOpt.get());
                    iconLabel.setForeground(getIconColor());
                    gbc.gridx = 0;
                    gbc.weightx = 0;
                    gbc.anchor = GridBagConstraints.CENTER;
                    add(iconLabel, gbc);
                }

                // Message
                JLabel messageLabel = new JLabel(message);
                messageLabel.setFont(javax.swing.UIManager.getFont("Evently.bodyFont"));
                messageLabel.setForeground(getTextColor());
                gbc.gridx = iconOpt.isPresent() ? 1 : 0;
                gbc.weightx = 1.0;
                gbc.anchor = GridBagConstraints.WEST;
                add(messageLabel, gbc);
            }

            @Override
            protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                Graphics2D g2d = (Graphics2D) g.create();
                g2d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

                // Background with rounded corners
                Color bgColor = getBackgroundColor();
                g2d.setColor(bgColor);
                int arc = UIScale.scale(12);
                g2d.fillRoundRect(0, 0, getWidth(), getHeight(), arc, arc);

                // Subtle border
                g2d.setColor(getBorderColor());
                g2d.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, arc, arc);

                g2d.dispose();
            }

            private String getIconFilename() {
                return switch (type) {
                    case SUCCESS -> "check.svg";
                    case ERROR -> "x.svg";
                    case WARNING -> "alert-triangle.svg";
                    case INFO -> "info.svg";
                };
            }

            private Color getIconColor() {
                return switch (type) {
                    case SUCCESS -> javax.swing.UIManager.getColor("Evently.success");
                    case ERROR -> javax.swing.UIManager.getColor("Evently.error");
                    case WARNING -> javax.swing.UIManager.getColor("Evently.warning");
                    case INFO -> javax.swing.UIManager.getColor("Evently.information");
                };
            }

            private Color getTextColor() {
                return javax.swing.UIManager.getColor("Evently.primaryText");
            }

            private Color getBackgroundColor() {
                return switch (type) {
                    case SUCCESS -> javax.swing.UIManager.getColor("Evently.success");
                    case ERROR -> javax.swing.UIManager.getColor("Evently.error");
                    case WARNING -> javax.swing.UIManager.getColor("Evently.warning");
                    case INFO -> javax.swing.UIManager.getColor("Evently.information");
                };
            }

            private Color getBorderColor() {
                Color bg = getBackgroundColor();
                // Slightly darker border
                return new Color(
                        Math.max(0, bg.getRed() - 30),
                        Math.max(0, bg.getGreen() - 30),
                        Math.max(0, bg.getBlue() - 30),
                        255);
            }
        }
    }
}