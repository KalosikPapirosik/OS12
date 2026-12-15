package org.example;

import com.github.kwhat.jnativehook.GlobalScreen;
import com.github.kwhat.jnativehook.NativeHookException;
import com.github.kwhat.jnativehook.keyboard.NativeKeyEvent;
import com.github.kwhat.jnativehook.keyboard.NativeKeyListener;

import java.awt.AWTException;
import java.awt.Dimension;
import java.awt.MouseInfo;
import java.awt.Point;
import java.awt.Robot;
import java.awt.Toolkit;
import java.awt.event.InputEvent;
import java.util.logging.Level;
import java.util.logging.Logger;

public class ArrowMouseControl implements NativeKeyListener {

    private static final int[] ZONE_PERCENTS = {50, 75, 25};

    private static final int SPEED_NORMAL = 10;
    private static final int SPEED_FAST = 30;
    private static final int SPEED_SLOW = 3;

    private static final int OPEN_PAINT_SECONDS = 10;

    private final Robot robot;
    private final int screenWidth;
    private final int screenHeight;

    private int zoneMode = 0;
    private int zoneMinX, zoneMaxX, zoneMinY, zoneMaxY;
    private int zoneThickness;

    private boolean controlEnabled = true;
    private int arrowPressCount = 0;

    private volatile boolean drawing = true;
    private volatile boolean stopRequested = false;

    public ArrowMouseControl() {
        try {
            robot = new Robot();
        } catch (AWTException e) {
            throw new RuntimeException("Robot creation failed", e);
        }

        Dimension size = Toolkit.getDefaultToolkit().getScreenSize();
        screenWidth = size.width;
        screenHeight = size.height;

        recalculateZone();
        teleportToHome();
    }

    public static void main(String[] args) {
        // Убираем служебные сообщения JNativeHook из консоли IDE.
        Logger logger = Logger.getLogger("com.github.kwhat.jnativehook");
        logger.setLevel(Level.OFF);

        new ArrowMouseControl().start();
    }

    private void start() {
        try {
            GlobalScreen.registerNativeHook();
            GlobalScreen.addNativeKeyListener(this);
        } catch (NativeHookException e) {
            System.err.println("Не удалось установить глобальный хук: " + e.getMessage());
            return;
        }

        System.out.println("Откройте Paint, разверните окно и сделайте его активным.");
        System.out.println("Рисование начнётся через " + OPEN_PAINT_SECONDS + " секунд.");
        System.out.println("Esc — отмена.");

        if (!countdown()) {
            System.out.println("Рисование отменено.");
            shutdown();
            return;
        }

        drawChannel();
        drawing = false;

        System.out.println();
        System.out.println("Швеллер нарисован.");
        System.out.println("Стрелки — движение курсора (инвертированное).");
        System.out.println("S — счётчик нажатий стрелок.");
        System.out.println("Z — зона 50% / 75% / 25%.");
        System.out.println("Space — в центр зоны, P — пауза, Esc — выход.");
    }

    private boolean countdown() {
        for (int i = OPEN_PAINT_SECONDS; i > 0; i--) {
            if (stopRequested) {
                return false;
            }
            System.out.println("До рисования: " + i + " с");
            sleep(1000);
        }
        return !stopRequested;
    }

    // ------------------------------------------------------------------
    // Автоматическое рисование швеллера
    // ------------------------------------------------------------------

    private void drawChannel() {
        // Фигура рисуется по центру экрана. В развёрнутом Paint это центр холста.
        int width = Math.min(380, screenWidth / 2);
        int height = Math.min(480, screenHeight / 2);
        int left = (screenWidth - width) / 2;
        int top = (screenHeight - height) / 2;
        int right = left + width;
        int bottom = top + height;
        int thickness = Math.max(30, Math.round(width * 0.16f));

        Point[] outline = {
                new Point(left, top),
                new Point(right, top),
                new Point(right, top + thickness),
                new Point(left + thickness, top + thickness),
                new Point(left + thickness, bottom - thickness),
                new Point(right, bottom - thickness),
                new Point(right, bottom),
                new Point(left, bottom),
                new Point(left, top)
        };

        robot.setAutoDelay(0);

        try {
            robot.mouseMove(outline[0].x, outline[0].y);
            sleep(100);
            robot.mousePress(InputEvent.BUTTON1_DOWN_MASK);

            for (int i = 1; i < outline.length && !stopRequested; i++) {
                drawLine(outline[i - 1], outline[i]);
            }

            sleep(80);
        } finally {
            robot.mouseRelease(InputEvent.BUTTON1_DOWN_MASK);
        }
    }

    private void drawLine(Point from, Point to) {
        int dx = to.x - from.x;
        int dy = to.y - from.y;
        int length = Math.max(Math.abs(dx), Math.abs(dy));
        int steps = Math.max(1, (length + 2) / 3);

        for (int i = 1; i <= steps; i++) {
            if (stopRequested) {
                return;
            }
            int x = from.x + dx * i / steps;
            int y = from.y + dy * i / steps;
            robot.mouseMove(x, y);
            robot.delay(3);
        }
    }

    // ------------------------------------------------------------------
    // Зона движения в форме швеллера
    // ------------------------------------------------------------------

    private void recalculateZone() {
        int percent = ZONE_PERCENTS[zoneMode];
        int zoneWidth = screenWidth * percent / 100;
        int zoneHeight = screenHeight * percent / 100;

        zoneMinX = (screenWidth - zoneWidth) / 2;
        zoneMaxX = zoneMinX + zoneWidth;
        zoneMinY = (screenHeight - zoneHeight) / 2;
        zoneMaxY = zoneMinY + zoneHeight;

        zoneThickness = Math.max(20, Math.round(zoneWidth * 16 / 100f));
    }

    /**
     * Швеллер — внешний прямоугольник без прямоугольной выемки справа.
     */
    private boolean isInsideChannel(int x, int y) {
        if (x < zoneMinX || x > zoneMaxX || y < zoneMinY || y > zoneMaxY) {
            return false;
        }

        int cutoutLeft = zoneMinX + zoneThickness;
        int cutoutTop = zoneMinY + zoneThickness;
        int cutoutBottom = zoneMaxY - zoneThickness;

        boolean insideCutout = x >= cutoutLeft && y > cutoutTop && y < cutoutBottom;
        return !insideCutout;
    }

    private void teleportToHome() {
        int x = zoneMinX + zoneThickness / 2;
        int y = (zoneMinY + zoneMaxY) / 2;
        robot.mouseMove(x, y);
    }

    private void moveCursor(int dx, int dy) {
        Point point = MouseInfo.getPointerInfo().getLocation();
        int x = point.x;
        int y = point.y;

        int steps = Math.abs(dx) + Math.abs(dy);
        for (int i = 0; i < steps; i++) {
            int nextX = x + Integer.signum(dx);
            int nextY = y + Integer.signum(dy);
            if (!isInsideChannel(nextX, nextY)) {
                break;
            }
            x = nextX;
            y = nextY;
        }

        robot.mouseMove(x, y);
    }

    // ------------------------------------------------------------------
    // Глобальные клавиши
    // ------------------------------------------------------------------

    @Override
    public void nativeKeyPressed(NativeKeyEvent e) {
        int code = e.getKeyCode();

        if (code == NativeKeyEvent.VC_ESCAPE) {
            stopRequested = true;
            shutdown();
            return;
        }

        // Во время автоматического рисования не реагируем на остальные клавиши.
        if (drawing) {
            return;
        }

        switch (code) {
            case NativeKeyEvent.VC_P:
                controlEnabled = !controlEnabled;
                System.out.println("Control: " + (controlEnabled ? "ON" : "OFF"));
                return;

            case NativeKeyEvent.VC_S:
                System.out.println("Нажатий стрелок: " + arrowPressCount);
                return;

            case NativeKeyEvent.VC_Z:
                zoneMode = (zoneMode + 1) % ZONE_PERCENTS.length;
                recalculateZone();
                teleportToHome();
                System.out.println("Зона: " + ZONE_PERCENTS[zoneMode] + "%");
                return;

            case NativeKeyEvent.VC_SPACE:
                teleportToHome();
                System.out.println("Курсор в центре зоны");
                return;
        }

        if (!controlEnabled) {
            return;
        }

        int speed = SPEED_NORMAL;
        boolean shift = (e.getModifiers() & NativeKeyEvent.SHIFT_MASK) != 0;
        boolean ctrl = (e.getModifiers() & NativeKeyEvent.CTRL_MASK) != 0;
        if (shift) speed = SPEED_FAST;
        if (ctrl) speed = SPEED_SLOW;

        switch (code) {
            case NativeKeyEvent.VC_UP:
                arrowPressCount++;
                moveCursor(0, speed);      // инвертировано: вверх = вниз
                break;
            case NativeKeyEvent.VC_DOWN:
                arrowPressCount++;
                moveCursor(0, -speed);     // инвертировано: вниз = вверх
                break;
            case NativeKeyEvent.VC_LEFT:
                arrowPressCount++;
                moveCursor(speed, 0);      // инвертировано: влево = вправо
                break;
            case NativeKeyEvent.VC_RIGHT:
                arrowPressCount++;
                moveCursor(-speed, 0);     // инвертировано: вправо = влево
                break;
        }
    }

    @Override
    public void nativeKeyReleased(NativeKeyEvent e) {
    }

    @Override
    public void nativeKeyTyped(NativeKeyEvent e) {
    }

    private void shutdown() {
        try {
            robot.mouseRelease(InputEvent.BUTTON1_DOWN_MASK);
        } catch (Exception ignored) {
        }

        try {
            GlobalScreen.unregisterNativeHook();
        } catch (NativeHookException ignored) {
        }
        System.exit(0);
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
