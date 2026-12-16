package kitsort;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

class Panel extends Screen {
    private static final int X = 12, W = 220, H = 128;
    private static final int PURPLE = 0x5B4BC4, BLUE = 0x55AAFF, WHITE = 0xFFFFFF, GRAY = 0x8A8892;

    private final KitSort mod;
    private long last = System.nanoTime();
    private float open, check, alpha;
    private final float[] hover = new float[3];
    private int waiting = -1; // какой бинд ждёт клавишу: 1 или 2

    Panel(KitSort mod) {
        super(Component.literal("modforcliend"));
        this.mod = mod;
        check = mod.enabled ? 1 : 0;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float partial) {
        // без стандартного затемнения: только панель
    }

    private int top() {
        return (height - H) / 2;
    }

    private int row(int mx, int my) {
        int i = Math.floorDiv(my - top() - 34, 26);
        return mx >= X + 8 && mx < X + W - 8 && i >= 0 && i < 3 ? i : -1;
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float partial) {
        long now = System.nanoTime();
        float dt = Math.min((now - last) / 1e9f, 0.05f);
        last = now;
        // плавность не зависит от FPS
        float k = 1 - (float) Math.exp(-14 * dt);
        open += (1 - open) * k;
        check += ((mod.enabled ? 1 : 0) - check) * k;
        alpha = open;
        int hovered = row(mx, my), y = top();
        for (int i = 0; i < 3; i++) hover[i] += ((i == hovered ? 1 : 0) - hover[i]) * k;

        g.pose().pushMatrix();
        g.pose().translate((open - 1) * 40, 0); // выезжает слева

        round(g, X, y, W, H, color(0x17161C, 0.92f));
        text(g, "modforcliend", X + 12, y + 10, WHITE);
        text(g, " by atalass", X + 12 + font.width("modforcliend"), y + 10, BLUE);
        g.fill(X + 12, y + 26, X + W - 12, y + 27, color(GRAY, 0.3f));

        for (int i = 0; i < 3; i++) {
            round(g, X + 8, y + 34 + i * 26, W - 16, 22, color(WHITE, 0.03f + 0.07f * hover[i]));
        }

        text(g, "Авто сортировка", X + 16, y + 41, WHITE);
        int bx = X + W - 30, by = y + 38;
        round(g, bx, by, 14, 14, color(mix(0x3A3844, PURPLE, check), 1));
        if (check > 0.05f) text(g, "✔", bx + 3, by + 3, color(WHITE, check));

        bindRow(g, 1, "Бинд сортировки", mod.toggleCode, y + 67);
        bindRow(g, 2, "Бинд отметки сундука", mod.markCode, y + 93);
        text(g, waiting > 0 ? "Нажми клавишу (Del: убрать)" : "Esc: закрыть", X + 12, y + H - 14, GRAY);

        g.pose().popMatrix();
    }

    private void bindRow(GuiGraphics g, int id, String label, int code, int y) {
        String name = waiting == id ? "..." : code <= 0 ? "нет"
                : InputConstants.Type.KEYSYM.getOrCreate(code).getDisplayName().getString();
        int w = Math.max(24, font.width(name) + 10);
        text(g, label, X + 16, y, WHITE);
        round(g, X + W - 16 - w, y - 4, w, 16, color(waiting == id ? PURPLE : 0x2A2931, 1));
        text(g, name, X + W - 16 - w + (w - font.width(name)) / 2, y, WHITE);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.button() != 0) return false;
        int i = row((int) event.x(), (int) event.y());
        if (i == 0) mod.enabled = !mod.enabled;
        waiting = i > 0 ? i : -1;
        return i >= 0;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (waiting < 0) return super.keyPressed(event);
        int key = event.key();
        if (key != GLFW.GLFW_KEY_ESCAPE) {
            mod.bind(waiting == 1, key == GLFW.GLFW_KEY_DELETE ? 0 : key);
        }
        waiting = -1;
        return true;
    }

    private int color(int rgb, float a) {
        int v = (int) (255 * Math.max(0, Math.min(1, a * alpha)));
        return (v << 24) | (rgb & 0xFFFFFF);
    }

    private void text(GuiGraphics g, String s, int x, int y, int c) {
        // цвет без альфы получает альфу анимации
        if ((c >>> 24) == 0) c = color(c, 1);
        if ((c >>> 24) > 4) g.drawString(font, s, x, y, c);
    }

    private static int mix(int a, int b, float t) {
        int out = 0;
        for (int shift = 0; shift <= 16; shift += 8) {
            int from = (a >> shift) & 255, to = (b >> shift) & 255;
            out |= (int) (from + (to - from) * t) << shift;
        }
        return out;
    }

    // прямоугольник со скруглёнными углами
    private static void round(GuiGraphics g, int x, int y, int w, int h, int c) {
        g.fill(x + 2, y, x + w - 2, y + 1, c);
        g.fill(x + 1, y + 1, x + w - 1, y + 2, c);
        g.fill(x, y + 2, x + w, y + h - 2, c);
        g.fill(x + 1, y + h - 2, x + w - 1, y + h - 1, c);
        g.fill(x + 2, y + h - 1, x + w - 2, y + h, c);
    }
}
