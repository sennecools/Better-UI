package com.senne.betterui;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class ChatUrlsTest {
    private static final String HASH = "0123456789abcdef0123456789abcdef";
    private static final String AVATAR = "https://cdn.discordapp.com/avatars/80351110224678912/" + HASH;
    private static final String EMOTE = "https://cdn.discordapp.com/emojis/41771983429993937";
    private static final String PROXIED = "https://images-ext-1.discordapp.net/external/AbC-123_x/https/example.com/cat.webp?animated=true";

    @ParameterizedTest
    @ValueSource(strings = {
        "https://cdn.discordapp.com/attachments/123/456/image.png",
        "https://cdn.discordapp.com/attachments/123/456/image.png?ex=65a1b2c3&is=658f3dc3&hm=0a1b2c3d&",
        "https://media.discordapp.net/attachments/123/456/clip.gif?width=400&height=300",
        "https://media.tenor.com/AbC-123_x/cat-dance.gif",
        "https://c.tenor.com/AbC-123_x/tenor.gif",
        "https://media1.tenor.com/m/AbC-123_x/cat-dance.gif",
        "https://media.giphy.com/media/l0HlBO7eyXzSZkJri/giphy.gif",
        "https://media1.giphy.com/media/v1.Y2lkPTc5/l0HlBO7eyXzSZkJri/giphy.gif?cid=790b7611&rid=giphy.gif&ct=g",
        "https://i.giphy.com/l0HlBO7eyXzSZkJri.gif",
        "https://static.klipy.com/ii/" + HASH + "/a8/02/rlqd4IQIW7XT3N4WvhT.webp",
        PROXIED,
        "https://images-ext-2.discordapp.net/external/AbC-123_x/https/example.com/cat.gif",
        "https://images-ext-1.discordapp.net/external/AbC-123_x/%3Fv%3D2/https/example.com/cat.png?width=400&height=300",
        "https://Images-Ext-1.DiscordApp.net/external/AbC-123_x/https/example.com/cat.gif",
        "https://CDN.DiscordApp.com/attachments/123/456/image.png",
        "HTTPS://media.tenor.com/AbC/cat.gif",
        "https://Media1.Tenor.COM/m/AbC/cat.gif"
    })
    void acceptsMediaFromTheApprovedHosts(String url) {
        assertTrue(ChatUrls.media(url));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {
        " ",
        "cdn.discordapp.com/attachments/1/2/a.png",
        "//cdn.discordapp.com/attachments/1/2/a.png",
        "/attachments/1/2/a.png",
        "https:",
        "https://",
        "https:///attachments/1/2/a.png",
        "https:cdn.discordapp.com/attachments/1/2/a.png",
        "https://cdn.discordapp.com/attachments/1/2/a b.png",
        "https://cdn.discordapp.com/attachments/1/2/a.png\n",
        "https://cdn.discordapp.com/attachments/1/2/%zz.png",
        " https://cdn.discordapp.com/attachments/1/2/a.png",
        "https://cdn.discordapp.com\\@evil.example/a.png"
    })
    void rejectsMissingAndMalformedUrls(String url) {
        assertRejected(url);
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "http://cdn.discordapp.com/attachments/1/2/a.png",
        "ftp://cdn.discordapp.com/attachments/1/2/a.png",
        "file://cdn.discordapp.com/etc/passwd",
        "file:///etc/passwd",
        "jar:https://cdn.discordapp.com/a.jar!/a.png",
        "data:image/png;base64,iVBORw0KGgo=",
        "javascript://cdn.discordapp.com/%0aalert(1)"
    })
    void rejectsEverySchemeButHttps(String url) {
        assertRejected(url);
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "https://evil.example/a.png",
        "https://discordapp.com/a.png",
        "https://tenor.com/a.gif",
        "https://giphy.com/a.gif",
        "https://eviltenor.com/a.gif",
        "https://evilgiphy.com/a.gif",
        "https://media1-tenor.com/a.gif",
        "https://media1.eviltenor.com/a.gif",
        "https://media1.tenor.com.evil.example/a.gif",
        "https://media1.giphy.com.evil.example/a.gif",
        "https://klipy.com/a.webp",
        "https://evilklipy.com/a.webp",
        "https://static.evilklipy.com/a.webp",
        "https://klipy.com.evil.net/a.webp",
        "https://static.klipy.com.evil.net/a.webp",
        "https://static.klipy.co/a.webp",
        "https://images-ext-1.discordapp.net.evil.net/external/a/https/b.com/a.webp",
        "https://evilimages-ext-1.discordapp.net/external/a/https/b.com/a.webp",
        "https://sub.images-ext-1.discordapp.net/external/a/https/b.com/a.webp",
        "https://images-ext-3.discordapp.net/external/a/https/b.com/a.webp",
        "https://images-ext-1.discordapp.com/external/a/https/b.com/a.webp",
        "https://media1.tenor.com./a.gif",
        "https://media1.tenor.co/a.gif",
        "https://media1.tenor.net/a.gif",
        "https://.tenor.com/a.gif",
        "https://media1..tenor.com/a.gif",
        "https://-media1.tenor.com/a.gif",
        "https://evil.example%2f.tenor.com/a.gif",
        "https://evil.example%00.tenor.com/a.gif",
        "https://evil.example\\.tenor.com/a.gif",
        "https://evil.example/.tenor.com/a.gif",
        "https://evil.example?.tenor.com/a.gif",
        "https://evil.example#.tenor.com/a.gif",
        "https://m\u0435dia1.tenor.com/a.gif",
        "https://sub.cdn.discordapp.com/a.png",
        "https://cdn.discordapp.com.evil.example/a.png",
        "https://evilcdn.discordapp.com/a.png",
        "https://cdn-discordapp.com/a.png",
        "https://cdn.discordapp.net/a.png",
        "https://media.discordapp.com/a.png",
        "https://cdn.discordapp.com./a.png",
        "https://evil.example/cdn.discordapp.com/a.png",
        "https://evil.example/?u=https://cdn.discordapp.com/a.png",
        "https://evil.example/#cdn.discordapp.com",
        "https://cdn.discordapp.c\u043Em/a.png",
        "https://cdn.discordapp.com%2eevil.example/a.png",
        "https://localhost/a.png",
        "https://127.0.0.1/a.png",
        "https://2130706433/a.png",
        "https://[::1]/a.png",
        "https://169.254.169.254/latest/meta-data",
        "https://192.168.1.1/a.png"
    })
    void rejectsLookalikeAndInternalHosts(String url) {
        assertRejected(url);
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "https://user@cdn.discordapp.com/attachments/1/2/a.png",
        "https://user:pass@cdn.discordapp.com/attachments/1/2/a.png",
        "https://@cdn.discordapp.com/attachments/1/2/a.png",
        "https://cdn.discordapp.com@evil.example/a.png",
        "https://cdn.discordapp.com:pass@evil.example/a.png",
        "https://user@media1.tenor.com/a.gif",
        "https://evil.example:pass@media1.giphy.com/a.gif",
        "https://media1.tenor.com@evil.example/a.gif",
        "https://evil.example@.tenor.com/a.gif",
        "https://user@static.klipy.com/a.webp",
        "https://user@images-ext-1.discordapp.net/external/a/https/b.com/a.webp"
    })
    void rejectsUserInfo(String url) {
        assertRejected(url);
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "https://cdn.discordapp.com:443/attachments/1/2/a.png",
        "https://cdn.discordapp.com:80/attachments/1/2/a.png",
        "https://cdn.discordapp.com:8443/attachments/1/2/a.png",
        "https://cdn.discordapp.com:/attachments/1/2/a.png",
        "https://cdn.discordapp.com:99999/attachments/1/2/a.png",
        "https://media1.tenor.com:443/a.gif",
        "https://media1.giphy.com:8443/a.gif",
        "https://static.klipy.com:443/a.webp",
        "https://images-ext-1.discordapp.net:443/external/a/https/b.com/a.webp"
    })
    void rejectsExplicitPorts(String url) {
        assertRejected(url);
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "https://cdn.discordapp.com/../a.png",
        "https://cdn.discordapp.com/attachments/../../a.png",
        "https://cdn.discordapp.com/attachments/1/2/..",
        "https://cdn.discordapp.com/attachments/%2e%2e/a.png",
        "https://cdn.discordapp.com/attachments/%2E./a.png",
        "https://cdn.discordapp.com/attachments/..%2fa.png",
        "https://cdn.discordapp.com/emojis/../41771983429993937.png",
        "https://cdn.discordapp.com/avatars/80351110224678912/../" + HASH + ".png",
        "https://media1.tenor.com/m/%2e%2e/a.gif",
        "https://images-ext-1.discordapp.net/external/../a.webp",
        "https://images-ext-1.discordapp.net/external/%2e%2e/a.webp"
    })
    void rejectsPathTraversal(String url) {
        assertRejected(url);
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "https://images-ext-1.discordapp.net/a.webp",
        "https://images-ext-1.discordapp.net/external.webp",
        "https://images-ext-1.discordapp.net/externals/a.webp",
        "https://images-ext-1.discordapp.net/%65xternal/a.webp",
        "https://images-ext-1.discordapp.net//external/a.webp",
        "https://images-ext-2.discordapp.net/attachments/1/2/a.webp",
        "https://images-ext-2.discordapp.net/a.webp?/external/"
    })
    void rejectsOtherPathsOnDiscordsProxy(String url) {
        assertRejected(url);
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "https://cdn.discordapp.com/attachments/123/456/party_cat.gif",
        "https://cdn.discordapp.com/attachments/123/456/party_cat.gif?ex=6a3f1b2c&is=6a3dc9ac&hm=0a1b2c3d&",
        "https://media.discordapp.net/attachments/123/456/photo.JPEG?width=400&height=300",
        "https://media.tenor.com/AbC-123_x/cat-dance.gif",
        "https://media1.tenor.com/m/AbC-123_x/cat-dance.gif",
        "https://media3.giphy.com/media/l0HlBO7eyXzSZkJri/giphy.gif?cid=790b7611&ct=g",
        "https://cdn.discordapp.com/stickers/749054660769218631.png",
        "https://cdn.discordapp.com/stickers/749054660769218631.png?size=160",
        "https://cdn.discordapp.com/stickers/749054660769218631.gif",
        "https://media.discordapp.net/stickers/749054660769218631.png?size=160",
        "https://media.discordapp.net/stickers/749054660769218631.gif?size=160",
        "https://cdn.discordapp.com/attachments/123/456/photo.webp",
        "https://static.klipy.com/ii/" + HASH + "/a8/02/rlqd4IQIW7XT3N4WvhT.webp",
        PROXIED
    })
    void recognisesImagesByTheirPath(String url) {
        assertTrue(ChatUrls.image(url));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {
        "https://cdn.discordapp.com/attachments/123/456/clip.mp4",
        "https://cdn.discordapp.com/attachments/123/456/notes.txt?name=cat.gif",
        "https://cdn.discordapp.com/attachments/123/456/cat.gif.zip",
        "https://cdn.discordapp.com/attachments/123/456/gif",
        "http://cdn.discordapp.com/attachments/123/456/cat.gif",
        "https://media1.tenor.com/m/AbC-123_x/cat-dance.mp4",
        "https://www.tenor.com/view/cat-dance-gif-123456",
        "https://www.giphy.com/gifs/cat-l0HlBO7eyXzSZkJri",
        "https://cdn.discordapp.com/stickers/749054660769218631.json",
        "https://static.klipy.com/ii/" + HASH + "/a8/02/Jcn9VjRQ7Ez1RI8mkmq.mp4",
        "https://images-ext-1.discordapp.net/external/AbC-123_x/https/example.com/cat.mp4?animated=true",
        "https://eviltenor.com/cat.gif",
        "https://evil.example/stickers/749054660769218631.png",
        "https://evil.example/cat.gif"
    })
    void leavesOtherLinksAlone(String url) {
        assertFalse(ChatUrls.image(url));
    }

    @ParameterizedTest
    @ValueSource(strings = {".png", ".gif"})
    void acceptsEmotes(String extension) {
        assertTrue(ChatUrls.emote(EMOTE + extension));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        EMOTE,
        EMOTE + ".svg",
        EMOTE + ".png.exe",
        EMOTE + ".png/extra",
        "https://cdn.discordapp.com/emojis/.png",
        "https://cdn.discordapp.com/emojis/pepe.png",
        "https://cdn.discordapp.com/emojis/-1.png",
        "https://cdn.discordapp.com/emojis/1/2.png",
        "https://cdn.discordapp.com/x/emojis/41771983429993937.png",
        "https://cdn.discordapp.com/attachments/1/2/a.png",
        AVATAR + ".png",
        "https://media.discordapp.net/emojis/41771983429993937.png",
        "https://media.tenor.com/emojis/41771983429993937.gif"
    })
    void rejectsOtherPathsAndHostsAsEmotes(String url) {
        assertFalse(ChatUrls.emote(url));
    }

    @ParameterizedTest
    @ValueSource(strings = {".png", ".gif", ".webp", ".jpg", ".png?size=32", ".webp?size=128"})
    void acceptsAvatars(String suffix) {
        assertTrue(ChatUrls.avatar(AVATAR + suffix));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0.png", "1.png", "2.png", "3.png", "4.png", "5.png", "0.png?size=64"})
    void acceptsDefaultAvatars(String file) {
        assertTrue(ChatUrls.avatar("https://cdn.discordapp.com/embed/avatars/" + file));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "https://cdn.discordapp.com/embed/avatars/.png",
        "https://cdn.discordapp.com/embed/avatars/0",
        "https://cdn.discordapp.com/embed/avatars/6.png",
        "https://cdn.discordapp.com/embed/avatars/00.png",
        "https://cdn.discordapp.com/embed/avatars/-1.png",
        "https://cdn.discordapp.com/embed/avatars/a.png",
        "https://cdn.discordapp.com/embed/avatars/0.gif",
        "https://cdn.discordapp.com/embed/avatars/0.png.exe",
        "https://cdn.discordapp.com/embed/avatars/0.png/extra",
        "https://cdn.discordapp.com/embed/avatars/1/0.png",
        "https://cdn.discordapp.com/embed/avatars/../avatars/0.png",
        "https://cdn.discordapp.com/x/embed/avatars/0.png",
        "https://cdn.discordapp.com/avatars/0.png",
        "https://cdn.discordapp.com/embed/avatars/80351110224678912/" + HASH + ".png",
        "https://media.discordapp.net/embed/avatars/0.png",
        "https://media.giphy.com/embed/avatars/0.png",
        "http://cdn.discordapp.com/embed/avatars/0.png",
        "https://cdn.discordapp.com:443/embed/avatars/0.png",
        "https://user@cdn.discordapp.com/embed/avatars/0.png",
        "https://cdn.discordapp.com.evil.example/embed/avatars/0.png"
    })
    void rejectsLookalikesOfDefaultAvatars(String url) {
        assertFalse(ChatUrls.avatar(url));
    }

    @Test
    void acceptsAnimatedAvatars() {
        assertTrue(ChatUrls.avatar("https://cdn.discordapp.com/avatars/80351110224678912/a_" + HASH + ".gif?size=64"));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        AVATAR,
        AVATAR + ".svg",
        AVATAR + ".png/extra",
        "https://cdn.discordapp.com/avatars/80351110224678912/.png",
        "https://cdn.discordapp.com/avatars/80351110224678912/not-a-hash.png",
        "https://cdn.discordapp.com/avatars/80351110224678912/b_" + HASH + ".png",
        "https://cdn.discordapp.com/avatars/someone/" + HASH + ".png",
        "https://cdn.discordapp.com/avatars/" + HASH + ".png",
        "https://cdn.discordapp.com/x/avatars/80351110224678912/" + HASH + ".png",
        "https://cdn.discordapp.com/attachments/1/2/a.png",
        EMOTE + ".png",
        "https://media.discordapp.net/avatars/80351110224678912/" + HASH + ".png",
        "https://media.giphy.com/avatars/80351110224678912/" + HASH + ".png"
    })
    void rejectsOtherPathsAndHostsAsAvatars(String url) {
        assertFalse(ChatUrls.avatar(url));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "http://cdn.discordapp.com",
        "https://cdn.discordapp.com:443",
        "https://user@cdn.discordapp.com",
        "https://cdn.discordapp.com.evil.example",
        "https://evil.example"
    })
    void rejectsValidPathsOnUntrustedOrigins(String origin) {
        assertRejected(origin + "/emojis/41771983429993937.png");
        assertRejected(origin + "/avatars/80351110224678912/" + HASH + ".png");
    }

    private static void assertRejected(String url) {
        assertFalse(ChatUrls.media(url), "media");
        assertFalse(ChatUrls.emote(url), "emote");
        assertFalse(ChatUrls.avatar(url), "avatar");
    }
}
