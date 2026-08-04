package com.agent.ui.service;

import com.agent.logging.AgentLog;

import javax.swing.JFrame;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.GraphicsDevice;
import java.awt.GraphicsEnvironment;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.Toolkit;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;

public final class BlackoutWindow {

    private static final List<JFrame> WINDOWS =
            new ArrayList<>();

    private BlackoutWindow() {
    }

    public static void showBlackout() {
        SwingUtilities.invokeLater(() -> {
            try {
                closeWindowsInternal();

                GraphicsEnvironment graphicsEnvironment =
                        GraphicsEnvironment
                                .getLocalGraphicsEnvironment();

                GraphicsDevice[] screens =
                        graphicsEnvironment.getScreenDevices();

                for (GraphicsDevice screen : screens) {
                    JFrame frame = createBlackoutFrame(screen);

                    frame.setVisible(true);
                    frame.toFront();
                    frame.requestFocusInWindow();

                    WINDOWS.add(frame);
                }

                AgentLog.success(
                        "Режим затемнения экрана включён"
                );

            } catch (Exception e) {
                AgentLog.error(
                        "Ошибка включения затемнения экрана: "
                                + safeMessage(e),
                        e
                );
            }
        });
    }

    public static void hideBlackout() {
        SwingUtilities.invokeLater(() -> {
            try {
                closeWindowsInternal();

                AgentLog.success(
                        "Режим затемнения экрана отключён"
                );

            } catch (Exception e) {
                AgentLog.error(
                        "Ошибка отключения затемнения экрана: "
                                + safeMessage(e),
                        e
                );
            }
        });
    }

    private static JFrame createBlackoutFrame(
            GraphicsDevice screen) {

        Rectangle bounds =
                screen.getDefaultConfiguration()
                        .getBounds();

        JFrame frame = new JFrame();

        frame.setUndecorated(true);
        frame.setAlwaysOnTop(true);
        frame.setResizable(false);
        frame.setDefaultCloseOperation(
                JFrame.DO_NOTHING_ON_CLOSE
        );
        frame.setBackground(Color.BLACK);

        JPanel panel = new JPanel();
        panel.setBackground(Color.BLACK);
        panel.setOpaque(true);

        frame.setContentPane(panel);
        frame.setCursor(createBlankCursor());
        frame.setBounds(bounds);

        return frame;
    }

    private static Cursor createBlankCursor() {
        BufferedImage cursorImage =
                new BufferedImage(
                        16,
                        16,
                        BufferedImage.TYPE_INT_ARGB
                );

        return Toolkit.getDefaultToolkit()
                .createCustomCursor(
                        cursorImage,
                        new Point(0, 0),
                        "blank"
                );
    }

    private static void closeWindowsInternal() {
        for (JFrame frame : WINDOWS) {
            try {
                frame.setVisible(false);
                frame.dispose();

            } catch (Exception e) {
                AgentLog.warn(
                        "Не удалось закрыть окно затемнения: "
                                + safeMessage(e)
                );
            }
        }

        WINDOWS.clear();
    }

    private static String safeMessage(Exception exception) {
        String message = exception.getMessage();

        return message == null || message.isBlank()
                ? exception.getClass().getSimpleName()
                : message;
    }
}