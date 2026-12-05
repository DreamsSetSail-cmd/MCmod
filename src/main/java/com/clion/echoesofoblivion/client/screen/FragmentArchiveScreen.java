package com.clion.echoesofoblivion.client.screen;

import com.clion.echoesofoblivion.client.ClientData;
import com.clion.echoesofoblivion.item.LoreFragmentItem;
import com.clion.echoesofoblivion.item.ModItems;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraftforge.registries.RegistryObject;

import java.util.ArrayList;
import java.util.List;

/**
 * 残片档案（The Archive，v3.2.0）——**你读过什么，而不是你带着什么**。
 *
 * <h2>为什么它必须存在</h2>
 *
 * <p>{@code docs/story-expansion.md} §8 从 v2.0.0 起就标着「❌ 未实现」：
 * 玩家无法在游戏内知道自己缺哪几段残片。13 段残片的价值在于**拼出编年史**，
 * 而一个不能清点自己缺口的考古学家是不合格的。
 *
 * <h2>为什么它只列「读过」，不列「拥有」</h2>
 *
 * <p>这一版之前，「拥有」是唯一的追踪方式，而它有明显的漏洞：
 * 残片一旦存进箱子、或者被静默区的龛拒绝发放，玩家就失去了线索。
 *
 * <p>更重要的理由是叙事上的：**档案记录的是知识，不是物品。**
 * 你把残片丢掉，不代表你没读过它；而一个文明留下的记录，
 * 其意义也从来不在纸张上。
 *
 * <h2>为什么未读的条目也显示位置</h2>
 *
 * <p>显示「还有 4 段没读」会让玩家去补全。而**只显示空位、不显示内容**，
 * 恰好是模组一直在说的那件事：缺席本身是有形状的。
 */
public class FragmentArchiveScreen extends Screen {

    private static final int PADDING = 16;
    private static final int ROW_HEIGHT = 16;

    /** 一行档案条目。 */
    private record Row(String fragmentId, LoreFragmentItem fragment, boolean read, int y) {
    }

    private final List<Row> rows = new ArrayList<>();
    private String unreadText;
    private String progressText;
    private String hintText;

    public FragmentArchiveScreen() {
        super(Component.translatable("screen.echoesofoblivion.archive"));
    }

    @Override
    protected void init() {
        this.rows.clear();
        this.unreadText = Component.translatable("screen.echoesofoblivion.archive.unread").getString();
        this.progressText = Component.translatable(
            "screen.echoesofoblivion.archive.progress",
            ClientData.readFragmentCount(), ModItems.fragments().size()).getString();
        this.hintText = Component.translatable("screen.echoesofoblivion.archive.hint").getString();

        int y = PADDING + 40;
        // 顺序与位掩码一致：ModItems.fragments() 的迭代顺序。
        int index = 0;
        for (var entry : ModItems.fragments().entrySet()) {
            Item item = entry.getValue().get();
            if (item instanceof LoreFragmentItem fragment) {
                rows.add(new Row(entry.getKey(), fragment,
                    ClientData.hasReadFragment(index), y));
            }
            y += ROW_HEIGHT;
            index++;
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics, mouseX, mouseY, partialTick);

        int centerX = width / 2;
        graphics.drawCenteredString(font, title, centerX, PADDING, 0xFFD6C8FF);
        graphics.drawCenteredString(font, progressText, centerX, PADDING + 16, 0xFF8A8A9A);

        int lineWidth = Math.max(160, (int) (width * 0.5));
        graphics.fill(centerX - lineWidth / 2, PADDING + 30,
            centerX + lineWidth / 2, PADDING + 31, 0xFF3A3A46);

        for (Row row : rows) {
            boolean hovered = isHoveringRow(row, mouseX, mouseY);
            // 已读：类别色调 + 标题；未读：灰暗的占位行，只有位置没有内容
            int color;
            String text;
            if (row.read()) {
                color = kindColor(row.fragment().kind().id());
                if (hovered) {
                    color = 0xFFFFFFFF;
                }
                text = Component.translatable(row.fragment().titleKey()).getString();
            } else {
                color = hovered ? 0xFF5A5A6A : 0xFF3E3E4A;
                text = unreadText;
            }
            graphics.drawString(font, text, centerX - lineWidth / 2 + 4, row.y(), color, false);
        }

        graphics.drawCenteredString(font, hintText, centerX, height - PADDING, 0xFF6E6E80);
    }

    private boolean isHoveringRow(Row row, double mouseX, double mouseY) {
        int lineWidth = Math.max(160, (int) (width * 0.5));
        int left = width / 2 - lineWidth / 2;
        return mouseX >= left && mouseX <= left + lineWidth
            && mouseY >= row.y() && mouseY < row.y() + ROW_HEIGHT;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button != 0) {
            return super.mouseClicked(mouseX, mouseY, button);
        }
        for (Row row : rows) {
            if (!row.read() || !isHoveringRow(row, mouseX, mouseY)) {
                continue;
            }
            // 已读的条目可以重新打开阅读——**重读是这一版的主题**。
            if (minecraft != null) {
                minecraft.setScreen(new FragmentScreen(
                    row.fragment().titleKey(),
                    row.fragment().textKey(),
                    row.fragment().kind().id()));
            }
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        // TAB 回到记忆图鉴。与图鉴里的 TAB 对称，形成「图鉴 <-> 档案」的双向切换。
        if (keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_TAB && minecraft != null) {
            minecraft.setScreen(new MemoryCodexScreen());
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    /** 类别 → 颜色。与 {@code FragmentScreen} 的映射保持一致。 */
    private static int kindColor(String kindId) {
        return switch (kindId) {
            case "log" -> 0xFF55FFFF;
            case "letter" -> 0xFFFFAA00;
            case "prayer" -> 0xFFFF55FF;
            default -> 0xFFC8C4BC;
        };
    }

    @Override
    public boolean isPauseScreen() {
        return true;
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return true;
    }

    /** 保留：与 ChatFormatting 的映射说明，方便将来加类别。 */
    @SuppressWarnings("unused")
    private static ChatFormatting toFormatting(String kindId) {
        return switch (kindId) {
            case "log" -> ChatFormatting.AQUA;
            case "letter" -> ChatFormatting.GOLD;
            case "prayer" -> ChatFormatting.LIGHT_PURPLE;
            default -> ChatFormatting.GRAY;
        };
    }
}
