package kitsort;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.lwjgl.glfw.GLFW;

import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Properties;
import java.util.Set;

public class KitSort implements ClientModInitializer {
    private static final int DELAY = 4; // тиков между перекладываниями (20 тиков = 1 сек)

    private final Properties chests = new Properties();
    private final Path file = FabricLoader.getInstance().getConfigDir().resolve("kitsort.properties");
    private final Set<Integer> tried = new HashSet<>();
    boolean enabled; // по умолчанию выключено
    int toggleCode, markCode;
    private boolean openHeld, toggleHeld, markHeld;
    private BlockPos usedChest;
    private long usedAt, ticks;
    private int menuId = -1, cooldown;
    private String category;

    @Override
    public void onInitializeClient() {
        load();
        toggleCode = Integer.parseInt(chests.getProperty("bind.toggle", "0"));
        markCode = Integer.parseInt(chests.getProperty("bind.mark", "0"));
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
    }

    private static boolean down(Minecraft mc, int code) {
        return code > 0 && InputConstants.isKeyDown(mc.getWindow(), code);
    }

    void bind(boolean toggle, int code) {
        if (toggle) toggleCode = code;
        else markCode = code;
        chests.setProperty(toggle ? "bind.toggle" : "bind.mark", "" + code);
        save();
        // чтобы только что назначенная клавиша не сработала сразу
        toggleHeld = markHeld = true;
    }

    private void tick(Minecraft mc) {
        ticks++;
        if (mc.player == null || mc.level == null || mc.gameMode == null) return;

        BlockPos looking = lookedChest(mc);
        boolean free = mc.screen == null; // не реагировать, пока открыт чат или меню

        boolean open = down(mc, GLFW.GLFW_KEY_B) && down(mc, GLFW.GLFW_KEY_U);
        if (free && open && !openHeld) mc.setScreen(new Panel(this));
        openHeld = open;

        boolean toggle = down(mc, toggleCode);
        if (free && toggle && !toggleHeld) {
            enabled = !enabled;
            say(mc, enabled ? "Сортировка включена" : "Сортировка выключена");
        }
        toggleHeld = toggle;

        boolean mark = down(mc, markCode);
        if (free && mark && !markHeld) {
            if (looking != null) mark(mc, looking);
            else say(mc, "Наведись на сундук");
        }
        markHeld = mark;

        if (mc.screen == null) {
            menuId = -1;
            if (looking != null && mc.options.keyUse.isDown()) {
                usedChest = looking;
                usedAt = ticks;
            }
            return;
        }

        if (!(mc.screen instanceof ContainerScreen) || !(mc.player.containerMenu instanceof ChestMenu menu)) return;

        if (menu.containerId != menuId) {
            menuId = menu.containerId;
            tried.clear();
            cooldown = DELAY * 2;
            // только сундук, по которому ты кликнул, а не меню сервера
            category = usedChest != null && ticks - usedAt < 40 ? chests.getProperty(id(mc, usedChest)) : null;
            usedChest = null;
        }

        if (!enabled || category == null || --cooldown > 0 || !menu.getCarried().isEmpty()) return;

        int size = menu.slots.size();
        for (int i = size - 36; i < size; i++) {
            ItemStack stack = menu.slots.get(i).getItem();
            if (!stack.isEmpty() && category.equals(categoryOf(stack)) && tried.add(i)) {
                mc.gameMode.handleInventoryMouseClick(menu.containerId, i, 0, ClickType.QUICK_MOVE, mc.player);
                cooldown = DELAY;
                return;
            }
        }
    }

    private BlockPos lookedChest(Minecraft mc) {
        if (mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK
                && mc.level.getBlockState(hit.getBlockPos()).getBlock() instanceof ChestBlock) {
            return hit.getBlockPos();
        }
        return null;
    }

    private void mark(Minecraft mc, BlockPos pos) {
        ItemStack held = mc.player.getMainHandItem();
        String cat = held.isEmpty() ? null : categoryOf(held);
        if (!held.isEmpty() && cat == null) {
            say(mc, "Для этого предмета нет категории");
            return;
        }
        set(mc, pos, cat);
        BlockState state = mc.level.getBlockState(pos);
        if (state.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
            set(mc, pos.relative(ChestBlock.getConnectedDirection(state)), cat);
        }
        save();
        say(mc, cat == null ? "Отметка снята" : "Сундук: " + cat);
    }

    private void set(Minecraft mc, BlockPos pos, String cat) {
        if (cat == null) chests.remove(id(mc, pos));
        else chests.setProperty(id(mc, pos), cat);
    }

    private String id(Minecraft mc, BlockPos pos) {
        String server = mc.getCurrentServer() == null ? "local" : mc.getCurrentServer().ip;
        return server + "|" + mc.level.dimension() + "|" + pos.asLong();
    }

    private static String categoryOf(ItemStack stack) {
        String n = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
        if (n.equals("totem_of_undying")) return "тотемы";
        if (n.endsWith("_log") || n.endsWith("_wood") || n.endsWith("_planks")) return "дерево";
        if (n.endsWith("_ore")) return "руды";
        if (n.equals("experience_bottle")) return "опыт";
        if (n.endsWith("_helmet")) return "шлемы";
        if (n.endsWith("_chestplate")) return "нагрудники";
        if (n.endsWith("_leggings")) return "штаны";
        if (n.endsWith("_boots")) return "ботинки";
        if (n.equals("shield")) return "щиты";
        if (n.endsWith("_sword")) return "мечи";
        if (n.equals("bow")) return "луки";
        if (n.endsWith("arrow")) return "стрелы";
        if (n.endsWith("_pickaxe")) return "кирки";
        if (n.endsWith("_axe")) return "топоры";
        if (n.endsWith("_shovel")) return "лопаты";
        if (n.endsWith("_hoe")) return "мотыги";
        if (n.equals("fishing_rod")) return "удочки";
        if (n.endsWith("golden_apple")) return "яблоки";
        if (n.startsWith("cooked_")) return "еда";
        return null;
    }

    private void say(Minecraft mc, String text) {
        mc.player.displayClientMessage(Component.literal("[modforcliend] " + text), true);
    }

    private void load() {
        if (!Files.exists(file)) return;
        try (Reader r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            chests.load(r);
        } catch (Exception e) {
            System.err.println("[modforcliend] " + e);
        }
    }

    private void save() {
        try (Writer w = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
            chests.store(w, "KitSort");
        } catch (Exception e) {
            System.err.println("[modforcliend] " + e);
        }
    }
}
