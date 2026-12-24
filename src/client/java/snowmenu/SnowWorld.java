package snowmenu;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.client.gui.components.AbstractWidget;
import org.lwjgl.glfw.GLFW;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/** Весь снег: снежинки, сугробы на кнопках и комки. Сохраняется, пока игра запущена. */
public class SnowWorld {
    private static final float MAX_PILE = 8, MAX_R = 18;

    private static class Pile {
        int x, y;
        float[] h;
        Pile(int x, int y, int w) { this.x = x; this.y = y; h = new float[w]; }
    }
    private static class Ball {
        float x, y, r, vx, vy;
        int decor; // 0 пусто, 1 лицо, 2 пуговицы, 3 ведро, 4 цилиндр, 5 шарф, 6 руки
        Ball(float x, float y, float r) { this.x = x; this.y = y; this.r = r; }
    }
    private static class Flake { float x, y, speed, phase; }

    private final Random random = new Random();
    private final Map<String, Pile> piles = new HashMap<>();
    private final List<Flake> flakes = new ArrayList<>();
    private final List<Ball> balls = new ArrayList<>();
    private Ball held;
    private boolean leftWas, rightWas;
    private long last;
    private boolean middleWas, bWas, cWas, hWas, blizzard, help = true;
    private float wind;
    private static final Path SAVE = FabricLoader.getInstance().getConfigDir().resolve("snowmenu.txt");

    SnowWorld() {
        try {
            for (String line : Files.readAllLines(SAVE)) {
                String[] v = line.split(" ");
                Ball b = new Ball(Float.parseFloat(v[0]), Float.parseFloat(v[1]), Float.parseFloat(v[2]));
                b.decor = Integer.parseInt(v[3]);
                balls.add(b);
            }
        } catch (IOException | RuntimeException ignored) {
            // нет сохранения или файл испорчен: начинаем с пустого меню
        }
    }

    void save() {
        List<String> lines = new ArrayList<>();
        for (Ball b : balls) lines.add(b.x + " " + b.y + " " + b.r + " " + b.decor);
        try {
            Files.write(SAVE, lines);
        } catch (IOException e) {
            System.err.println("snowmenu: не удалось сохранить: " + e);
        }
    }

    private static void sound(float pitch) {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.SNOW_BREAK, pitch));
    }

    private void updateKeys(long window) {
        boolean b = GLFW.glfwGetKey(window, GLFW.GLFW_KEY_B) == GLFW.GLFW_PRESS;
        boolean c = GLFW.glfwGetKey(window, GLFW.GLFW_KEY_C) == GLFW.GLFW_PRESS;
        boolean h = GLFW.glfwGetKey(window, GLFW.GLFW_KEY_H) == GLFW.GLFW_PRESS;
        if (b && !bWas) blizzard = !blizzard;
        if (c && !cWas) {
            balls.clear();
            piles.values().forEach(p -> Arrays.fill(p.h, 0));
            held = null;
        }
        if (h && !hWas) help = !help;
        bWas = b;
        cWas = c;
        hWas = h;
        if (GLFW.glfwGetKey(window, GLFW.GLFW_KEY_LEFT) == GLFW.GLFW_PRESS) wind = -60;
        else if (GLFW.glfwGetKey(window, GLFW.GLFW_KEY_RIGHT) == GLFW.GLFW_PRESS) wind = 60;
        else wind *= 0.98f;
    }

    private void splat(Ball b) {
        for (Pile p : piles.values()) {
            for (int i = 0; i < p.h.length; i++) {
                if (Math.abs(p.x + i - b.x) <= b.r * 2 && Math.abs(p.y - (b.y + b.r)) <= 4) {
                    p.h[i] = Math.min(MAX_PILE, p.h[i] + b.r / 3);
                }
            }
        }
        sound(1.4f);
    }

    void opened() {
        last = System.nanoTime();
        held = null;
        leftWas = rightWas = true; // не реагировать на уже зажатую кнопку
    }

    void update(List<AbstractWidget> widgets, int width, int height, int mx, int my) {
        long now = System.nanoTime();
        float dt = Math.min((now - last) / 1e9f, 0.05f);
        last = now;

        Set<String> alive = new HashSet<>();
        for (AbstractWidget w : widgets) {
            if (w.visible) addPile(alive, w.getX(), w.getY(), w.getWidth());
        }
        addPile(alive, 0, height, width); // земля внизу экрана
        piles.keySet().retainAll(alive);

        updateKeys(GLFW.glfwGetCurrentContext());
        updateFlakes(dt, width, height);
        updateMouse(mx, my, dt);
        updateBalls(dt, width, height);
    }

    private void addPile(Set<String> alive, int x, int y, int w) {
        if (w <= 0) return;
        String key = x + ":" + y + ":" + w;
        alive.add(key);
        piles.computeIfAbsent(key, k -> new Pile(x, y, w));
    }

    private void updateFlakes(float dt, int width, int height) {
        while (flakes.size() < (blizzard ? width : width / 3)) {
            Flake f = new Flake();
            f.x = random.nextFloat() * width;
            f.y = -random.nextFloat() * height;
            f.speed = 18 + random.nextFloat() * 30;
            f.phase = random.nextFloat() * 6.3f;
            flakes.add(f);
        }
        for (Iterator<Flake> it = flakes.iterator(); it.hasNext(); ) {
            Flake f = it.next();
            float oldY = f.y;
            f.y += f.speed * (blizzard ? 2.5f : 1) * dt;
            f.phase += dt * 2;
            f.x += ((float) Math.sin(f.phase) * 8 + wind) * dt;
            if (f.x < 0) f.x += width;
            if (f.x >= width) f.x -= width;
            boolean landed = f.y > height;
            for (Pile p : piles.values()) {
                int i = (int) Math.floor(f.x) - p.x;
                if (i < 0 || i >= p.h.length) continue;
                float top = p.y - p.h[i];
                if (oldY <= top && f.y >= top) {
                    for (int d = -2; d <= 2; d++) {
                        int j = i + d;
                        if (j >= 0 && j < p.h.length) {
                            p.h[j] = Math.min(MAX_PILE, p.h[j] + 0.9f - Math.abs(d) * 0.3f);
                        }
                    }
                    landed = true;
                    break;
                }
            }
            if (landed) it.remove();
        }
    }

    private Ball ballAt(double x, double y) {
        for (int i = balls.size() - 1; i >= 0; i--) {
            Ball b = balls.get(i);
            if (Math.hypot(x - b.x, y - b.y) <= b.r) return b;
        }
        return null;
    }

    /** Забирает снег вокруг точки, возвращает, сколько забрали. */
    private float scoop(float x, float y, float reach) {
        float taken = 0;
        for (Pile p : piles.values()) {
            for (int i = 0; i < p.h.length; i++) {
                if (Math.abs(p.x + i - x) > reach || p.h[i] <= 0) continue;
                if (y < p.y - p.h[i] - reach || y > p.y + 2) continue;
                taken += p.h[i];
                p.h[i] = 0;
            }
        }
        return taken;
    }

    boolean touches(double x, double y) {
        if (ballAt(x, y) != null) return true;
        for (Pile p : piles.values()) {
            int i = (int) x - p.x;
            if (i >= 0 && i < p.h.length && p.h[i] >= 1 && y < p.y && y >= p.y - p.h[i] - 2) return true;
        }
        return false;
    }

    private void updateMouse(int mx, int my, float dt) {
        long window = GLFW.glfwGetCurrentContext();
        boolean left = GLFW.glfwGetMouseButton(window, GLFW.GLFW_MOUSE_BUTTON_LEFT) == GLFW.GLFW_PRESS;
        boolean right = GLFW.glfwGetMouseButton(window, GLFW.GLFW_MOUSE_BUTTON_RIGHT) == GLFW.GLFW_PRESS;

        if (left && !leftWas) {
            held = ballAt(mx, my);
            if (held == null && touches(mx, my)) {
                float taken = scoop(mx, my, 6);
                if (taken > 0) {
                    held = new Ball(mx, my, grow(3, taken));
                    balls.add(held);
                    sound(1);
                }
            }
        }
        if (!left) held = null;
        if (held != null) {
            // скорость мыши становится скоростью броска
            float step = Math.max(dt, 0.001f);
            held.vx = held.vx * 0.6f + (mx - held.x) / step * 0.4f;
            held.vy = held.vy * 0.6f + (my - held.y) / step * 0.4f;
            held.x = mx;
            held.y = my;
            held.r = grow(held.r, scoop(mx, my, held.r));
        }
        if (right && !rightWas) {
            Ball b = ballAt(mx, my);
            if (b != null) b.decor = (b.decor + 1) % 7;
        }
        boolean middle = GLFW.glfwGetMouseButton(window, GLFW.GLFW_MOUSE_BUTTON_MIDDLE) == GLFW.GLFW_PRESS;
        if (middle && !middleWas) {
            Ball b = ballAt(mx, my);
            if (b != null) {
                balls.remove(b);
                if (b == held) held = null;
                sound(0.7f);
            }
        }
        middleWas = middle;
        leftWas = left;
        rightWas = right;
    }

    private static float grow(float r, float snow) {
        return Math.min(MAX_R, (float) Math.sqrt(r * r + snow * 0.35f));
    }

    private void updateBalls(float dt, int width, int height) {
        balls.sort((a, b) -> Float.compare(b.y, a.y)); // нижние первыми
        for (int i = 0; i < balls.size(); i++) {
            Ball a = balls.get(i);
            if (a == held) continue;
            float floor = height - a.r;
            for (Pile p : piles.values()) {
                float surface = p.y - a.r;
                if (a.x >= p.x && a.x < p.x + p.h.length && a.y <= surface + 3) floor = Math.min(floor, surface);
            }
            for (int j = 0; j < i; j++) {
                Ball b = balls.get(j);
                float rest = b.y - (a.r + b.r) * 0.82f;
                if (b != held && Math.abs(a.x - b.x) < b.r && a.y <= rest + 4) floor = Math.min(floor, rest);
            }
            a.vy += 350 * dt;
            a.y += a.vy * dt;
            a.x += a.vx * dt;
            a.vx *= (float) Math.pow(0.3, dt);
            if (a.y >= floor) {
                // маленький снежок на большой скорости разбивается
                if (a.r < 9 && Math.hypot(a.vx, a.vy) > 280) {
                    a.y = floor;
                    splat(a);
                    balls.remove(i--);
                    continue;
                }
                a.vx *= 0.8f;
                a.y = floor;
                a.vy = 0;
            }
            a.x = Math.max(a.r, Math.min(width - a.r, a.x));
        }
    }

    void draw(GuiGraphics g) {
        for (Pile p : piles.values()) {
            for (int i = 0; i < p.h.length; i++) {
                int h = Math.round(p.h[i]);
                if (h > 0) g.fill(p.x + i, p.y - h, p.x + i + 1, p.y, 0xFFF4F8FF);
            }
        }
        for (Ball b : balls) drawBall(g, b);
        for (Flake f : flakes) g.fill((int) f.x, (int) f.y, (int) f.x + 2, (int) f.y + 2, 0xDDFFFFFF);
        if (help) {
            String[] lines = {"ЛКМ — лепить и кидать", "ПКМ — украсить, колёсико — убрать",
                    "B — метель, стрелки — ветер", "C — очистить, H — скрыть"};
            for (int i = 0; i < lines.length; i++) {
                g.drawString(Minecraft.getInstance().font, lines[i], 4, 4 + i * 10, 0xFFFFFFFF);
            }
        }
    }

    private void drawBall(GuiGraphics g, Ball b) {
        int cx = Math.round(b.x), cy = Math.round(b.y), r = Math.round(b.r);
        for (int dy = -r; dy < r; dy++) {
            int half = (int) Math.round(Math.sqrt(r * r - (dy + 0.5) * (dy + 0.5)));
            g.fill(cx - half, cy + dy, cx + half, cy + dy + 1, dy > r / 2 ? 0xFFC9D8EE : 0xFFF4F8FF);
        }
        if (b.decor == 1) {
            g.fill(cx - r / 2, cy - r / 3, cx - r / 2 + 2, cy - r / 3 + 2, 0xFF222222);
            g.fill(cx + r / 2 - 2, cy - r / 3, cx + r / 2, cy - r / 3 + 2, 0xFF222222);
            g.fill(cx, cy, cx + r * 3 / 4, cy + 2, 0xFFFF8C1A);
        } else if (b.decor == 2) {
            for (int k = -1; k <= 1; k++) g.fill(cx - 1, cy + k * r / 2 - 1, cx + 1, cy + k * r / 2 + 1, 0xFF222222);
        } else if (b.decor == 4) {
            g.fill(cx - r / 2, cy - r * 2, cx + r / 2, cy - r + 1, 0xFF1C1C22);
            g.fill(cx - r / 2, cy - r - 3, cx + r / 2, cy - r - 1, 0xFFC0392B);
            g.fill(cx - r, cy - r, cx + r, cy - r + 2, 0xFF1C1C22);
        } else if (b.decor == 5) {
            g.fill(cx - r * 3 / 4, cy + r / 2, cx + r * 3 / 4, cy + r / 2 + 3, 0xFFD63031);
            g.fill(cx + r / 4, cy + r / 2, cx + r / 4 + 3, cy + r + 4, 0xFFD63031);
        } else if (b.decor == 6) {
            for (int k = 0; k < r; k++) {
                g.fill(cx - r - k, cy - k / 2, cx - r - k + 1, cy - k / 2 + 2, 0xFF6B4423);
                g.fill(cx + r + k, cy - k / 2, cx + r + k + 1, cy - k / 2 + 2, 0xFF6B4423);
            }
        } else if (b.decor == 3) {
            g.fill(cx - r / 2, cy - r - r / 2, cx + r / 2, cy - r + 2, 0xFF7A8088);
            g.fill(cx - r * 3 / 4, cy - r + 1, cx + r * 3 / 4, cy - r + 3, 0xFF5C6168);
        }
    }
}
