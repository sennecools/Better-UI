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
public record Welcome(String name, String website, String patreon, String discord) implements CustomPacketPayload {
    public static final Type<Welcome> TYPE = Network.type("welcome");
    static final int MAX_NAME_LENGTH = 32;
    public static final StreamCodec<ByteBuf, Welcome> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.stringUtf8(MAX_NAME_LENGTH), Welcome::name,
            ByteBufCodecs.stringUtf8(ServerSettings.MAX_LENGTH), Welcome::website,
            ByteBufCodecs.stringUtf8(ServerSettings.MAX_LENGTH), Welcome::patreon,
            ByteBufCodecs.stringUtf8(ServerSettings.MAX_LENGTH), Welcome::discord,
            Welcome::new);
    static final Welcome NONE = new Welcome("", "", "", "");
    static final int[] NAME_COLORS = {0xF59E0B, 0xFDE68A};
    static final int LINK_COLOR = 0xFFD257;
    static final int CLICK_COLOR = 0x9A9A9A;

    record Link(String label, String url) {
        Style click() {
            return Style.EMPTY.withClickEvent(new ClickEvent(ClickEvent.Action.OPEN_URL, url))
                    .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal(url)));
        }

        /** The whole line of this link, all of it open to a click. */
        MutableComponent text() {
            return Component.empty().withStyle(click())
                    .append(Component.literal(label).withStyle(Style.EMPTY.withColor(LINK_COLOR)))
                    .append(Component.literal(" (click)").withStyle(Style.EMPTY.withColor(CLICK_COLOR).withItalic(true)));
        }
    }

    List<Link> links() {
        return Stream.of(new Link("Visit our website", website), new Link("Support us on Patreon", patreon),
                        new Link("Join our Discord", discord))
                .filter(link -> !link.url.isEmpty())
                .toList();
    }

    /** The same lines as coloured text, for a chat that does not draw the picture. */
    Component message() {
        MutableComponent message = Component.empty()
                .append(ColoredText.gradient(name, NAME_COLORS).withStyle(style -> style.withBold(true)));
        links().forEach(link -> message.append("\n").append(link.text()));
        return message;
    }

    @Override
    public Type<Welcome> type() {
        return TYPE;
    }
}
