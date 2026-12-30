package com.senne.betterui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.Set;
import java.util.UUID;
import net.minecraft.SharedConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.server.Bootstrap;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.client.settings.KeyModifier;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.lwjgl.glfw.GLFW;

class NoticeKeysTest {
    private static final UUID REQUEST = UUID.fromString("5f2b1c1e-0c4f-4a57-9b0e-3b1f0f6a7c11");
    private static final InputConstants.Key Y = InputConstants.Type.KEYSYM.getOrCreate(InputConstants.KEY_Y);
    private static final InputConstants.Key SIDE_BUTTON = InputConstants.Type.MOUSE.getOrCreate(4);

    private final NoticeKeys.Claims claims = new NoticeKeys.Claims();

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static KeyMapping mapping(String name, KeyModifier modifier) {
        return new KeyMapping("test." + name, KeyConflictContext.IN_GAME, modifier, Y, "test");
    }

    @ParameterizedTest
    @CsvSource({
        "TRADE_REQUEST, requests review, requests decline",
        "GAMES_INVITE, requests review, requests decline",
        "COINFLIP_INVITE, coinflip review, coinflip decline"
    })
    void acceptOnlyOpensTheReview(NoticeKind kind, String accept, String decline) {
        assertEquals(accept + " " + REQUEST, NoticeKeys.command(kind, REQUEST, true));
        assertEquals(decline + " " + REQUEST, NoticeKeys.command(kind, REQUEST, false));
    }

    @ParameterizedTest
    @EnumSource(NoticeKind.class)
    void onlyInvitationsWithARequestSendACommand(NoticeKind kind) {
        boolean invitation = Set.of(NoticeKind.TRADE_REQUEST, NoticeKind.GAMES_INVITE, NoticeKind.COINFLIP_INVITE).contains(kind);
        for (boolean accept : new boolean[] {true, false}) {
            assertEquals(invitation, NoticeKeys.command(kind, REQUEST, accept) != null);
            assertNull(NoticeKeys.command(kind, null, accept));
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void aUsedPressKeepsItsRepeatsAndReleaseAfterTheInvitationIsGone(boolean mouse) {
        InputConstants.Key key = mouse ? SIDE_BUTTON : Y;
        assertTrue(claims.take(key, GLFW.GLFW_PRESS, () -> true));
        assertTrue(claims.take(key, GLFW.GLFW_REPEAT, () -> false));
        assertTrue(claims.take(key, GLFW.GLFW_RELEASE, () -> false));

        assertFalse(claims.take(key, GLFW.GLFW_PRESS, () -> false));
        assertFalse(claims.take(key, GLFW.GLFW_REPEAT, () -> true));
        assertFalse(claims.take(key, GLFW.GLFW_RELEASE, () -> true));
    }

    @Test
    void aKeyHeldBeforeTheInvitationStaysWithTheGame() {
        assertFalse(claims.take(Y, GLFW.GLFW_PRESS, () -> false));
        assertFalse(claims.take(Y, GLFW.GLFW_REPEAT, () -> true));
        assertFalse(claims.take(Y, GLFW.GLFW_RELEASE, () -> true));
    }

    @Test
    void otherKeysPassWhileAUsedKeyIsHeld() {
        assertTrue(claims.take(Y, GLFW.GLFW_PRESS, () -> true));
        assertFalse(claims.take(SIDE_BUTTON, GLFW.GLFW_PRESS, () -> false));
        assertFalse(claims.take(SIDE_BUTTON, GLFW.GLFW_RELEASE, () -> false));
        assertTrue(claims.take(Y, GLFW.GLFW_RELEASE, () -> false));
    }

    @Test
    void theCloserBindingWinsAndEqualOnesReview() {
        KeyMapping plain = mapping("plain", KeyModifier.NONE);
        KeyMapping control = mapping("control", KeyModifier.CONTROL);
        KeyMapping other = mapping("other", KeyModifier.NONE);

        assertSame(control, NoticeKeys.pick(plain, control, mapping -> true));
        assertSame(control, NoticeKeys.pick(control, plain, mapping -> true));
        assertSame(plain, NoticeKeys.pick(plain, other, mapping -> true));
        assertSame(other, NoticeKeys.pick(plain, other, mapping -> mapping == other));
        assertNull(NoticeKeys.pick(plain, other, mapping -> false));
    }

    @Test
    void theLabelFollowsTheBinding() {
        InputConstants.Key before = NoticeKeys.ACCEPT.getKey();
        try {
            NoticeKeys.ACCEPT.setKeyModifierAndCode(KeyModifier.NONE, SIDE_BUTTON);
            String side = NoticeKeys.acceptLabel();
            assertEquals(SIDE_BUTTON.getDisplayName().getString(), side);
            NoticeKeys.ACCEPT.setKeyModifierAndCode(KeyModifier.CONTROL, SIDE_BUTTON);
            assertNotEquals(side, NoticeKeys.acceptLabel());
        } finally {
            NoticeKeys.ACCEPT.setKeyModifierAndCode(KeyModifier.NONE, before);
        }
    }

    @Test
    void theDefaultsAreYAndN() {
        assertEquals(InputConstants.KEY_Y, NoticeKeys.ACCEPT.getDefaultKey().getValue());
        assertEquals(InputConstants.KEY_N, NoticeKeys.DECLINE.getDefaultKey().getValue());
    }
}
