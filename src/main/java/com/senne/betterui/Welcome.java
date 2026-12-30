package com.senne.betterui;

import io.netty.buffer.ByteBuf;
import java.util.List;
import java.util.stream.Stream;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** What a server says to a player who joins: its name and where else to find it. An empty link is left out. */
public record Welcome(String name, String discord, String website) implements CustomPacketPayload {
    public static final Type<Welcome> TYPE = Network.type("welcome");
    static final int MAX_NAME_LENGTH = 32;
    public static final StreamCodec<ByteBuf, Welcome> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.stringUtf8(MAX_NAME_LENGTH), Welcome::name,
            ByteBufCodecs.stringUtf8(ServerSettings.MAX_LENGTH), Welcome::discord,
            ByteBufCodecs.stringUtf8(ServerSettings.MAX_LENGTH), Welcome::website,
            Welcome::new);
    static final Welcome NONE = new Welcome("", "", "");
    static final int[] NAME_COLORS = {0xFF8FD2, 0xC58BFF, 0x5CE1FF};

    record Link(String label, int textColor, int buttonColor, String url) {
        Style click() {
            return Style.EMPTY.withClickEvent(new ClickEvent(ClickEvent.Action.OPEN_URL, url))
                    .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal(url)));
        }
    }

    List<Link> links() {
        return Stream.of(new Link("Discord", 0x7F8DFF, 0x5865F2, discord), new Link("Website", 0x5CE1FF, 0x1F8FB8, website))
                .filter(link -> !link.url.isEmpty())
                .toList();
    }

    /** Coloured text with links to click, for a chat that does not draw the picture. */
    Component message() {
        MutableComponent message = Component.empty()
                .append(ColoredText.gradient(name, NAME_COLORS).withStyle(style -> style.withBold(true)));
        List<Link> links = links();
        for (int index = 0; index < links.size(); index++) {
            Link link = links.get(index);
            message.append(index == 0 ? "\n" : "  ");
            // The zero width joiner stops clients before 4.2.0 from drawing their Discord logo in place of the word.
            message.append(Component.literal("[" + link.label + "\u200c]")
                    .withStyle(link.click().withColor(link.textColor).withBold(true)));
        }
        if (links.size() > 1) {
            message.append(Component.literal("   click one").withStyle(Style.EMPTY.withColor(0x888888).withItalic(true)));
        }
        return message;
    }

    @Override
    public Type<Welcome> type() {
        return TYPE;
    }
}
