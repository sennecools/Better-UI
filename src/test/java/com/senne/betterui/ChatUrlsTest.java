package com.senne.betterui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class ChatUrlsTest {
    private static final String HASH = "0123456789abcdef0123456789abcdef";
    private static final String AVATAR = "https://cdn.discordapp.com/avatars/80351110224678912/" + HASH;
    private static final String EMOTE = "https://cdn.discordapp.com/emojis/41771983429993937";
    private static final String PROXIED = "https://images-ext-1.discordapp.net/external/AbC-123_x/https/example.com/cat.webp?animated=true";
    private static final String CDN = "https://cdn.discordapp.com";
    private static final String PROXY = "https://media.discordapp.net";
    private static final String FILE = "/attachments/1187654321098765432/1298765432109876543/";
    private static final String SIGNATURE = "ex=6a3f1b2c&is=6a3dc9ac&hm=" + HASH + HASH;
    private static final String WEBP = "format=webp";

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
        "https://cdn.discordapp.com/attachments/123/456/clip.mkv",
        "https://cdn.discordapp.com/attachments/123/456/song.mp3",
        "https://cdn.discordapp.com/attachments/123/456/drawing.svg",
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
    @ValueSource(strings = {"png", "apng", "gif", "jpg", "jpeg", "jfif", "webp", "bmp", "tif", "tiff", "avif", "heic", "heif", "PNG", "HeiC"})
    void acceptsEveryPictureFormatAsAnAttachment(String extension) {
        for (String host : new String[] {CDN, PROXY}) {
            String url = host + FILE + "photo." + extension + "?" + SIGNATURE;
            assertTrue(ChatUrls.image(url), url);
            assertFalse(ChatUrls.video(url), url);
            assertTrue(ChatUrls.copy(url).startsWith(PROXY + FILE + "photo." + extension + "?" + SIGNATURE + "&" + WEBP), url);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"mp4", "m4v", "webm", "mov", "MP4", "MoV"})
    void acceptsVideoAttachmentsForTheirStill(String extension) {
        for (String host : new String[] {CDN, PROXY}) {
            String url = host + FILE + "clip." + extension + "?" + SIGNATURE;
            assertTrue(ChatUrls.image(url), url);
            assertTrue(ChatUrls.video(url), url);
            assertEquals(PROXY + FILE + "clip." + extension + "?" + SIGNATURE + "&" + WEBP, ChatUrls.copy(url));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"apng", "jfif", "bmp", "tif", "tiff", "avif", "heic", "heif", "mp4", "m4v", "webm", "mov"})
    void keepsTheNewFormatsToDiscordAttachments(String extension) {
        for (String url : new String[] {
            CDN + "/a." + extension,
            CDN + "/attachments/a." + extension,
            CDN + "/attachments/1/a." + extension,
            CDN + "/attachments/x/2/a." + extension,
            CDN + "/attachments/1/x/a." + extension,
            CDN + "/attachments/1/2/3/a." + extension,
            CDN + "/attachments/1/2/." + extension,
            CDN + "/attachments/123456789012345678901/2/a." + extension,
            CDN + "/ATTACHMENTS/1/2/a." + extension,
            CDN + "/%61ttachments/1/2/a." + extension,
            CDN + "//attachments/1/2/a." + extension,
            CDN + "/x/attachments/1/2/a." + extension,
            CDN + "/attachments/1/2/a%2fb." + extension,
            CDN + "/attachments/1/2/a%5Cb." + extension,
            CDN + "/attachments/1/2/a%00." + extension,
            CDN + "/attachments/1/2/a%0a." + extension,
            CDN + "/attachments/1/2/a." + extension + "/",
            CDN + "/attachments/1/2/a." + extension + ".exe",
            CDN + "/attachments/1/2/a?b=/attachments/1/2/a." + extension,
            CDN + "/attachments/1/2/a#." + extension,
            CDN + "/emojis/41771983429993937." + extension,
            "https://media.tenor.com/attachments/1/2/a." + extension,
            "https://media.giphy.com/attachments/1/2/a." + extension,
            "https://static.klipy.com/attachments/1/2/a." + extension,
            "https://images-ext-1.discordapp.net/external/a/https/cdn.discordapp.com/attachments/1/2/a." + extension
        }) {
            assertFalse(ChatUrls.image(url), url);
            assertFalse(ChatUrls.video(url), url);
            assertNull(ChatUrls.copy(url), url);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"png", "apng", "gif"})
    void drawsStickersFromBothDiscordHosts(String extension) {
        for (String host : new String[] {CDN, PROXY}) {
            String url = host + "/stickers/749054660769218631." + extension;
            assertTrue(ChatUrls.image(url), url);
            assertTrue(ChatUrls.image(url + "?size=160"), url);
            assertFalse(ChatUrls.video(url), url);
            assertNull(ChatUrls.copy(url), url);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {
        CDN + "/stickers/wave.apng",
        CDN + "/stickers/.apng",
        CDN + "/stickers/1/2.apng",
        CDN + "/x/stickers/1.apng",
        CDN + "/stickers/1.apng.exe",
        PROXY + "/stickers/749054660769218631.json",
        "https://media.tenor.com/stickers/1.apng",
        "https://evil.example/stickers/1.apng"
    })
    void leavesOtherStickerPathsAlone(String url) {
        assertFalse(ChatUrls.image(url));
    }

    @Test
    void asksForASmallCopyOfALargeSignedScreenshot() {
        String file = "/attachments/1187654321098765432/1298765432109876543/Screenshot_2026-12-27_5120x1440.png";
        assertEquals("https://media.discordapp.net" + file + "?" + SIGNATURE + "&format=webp&width=512&height=144&animated=true",
                ChatUrls.copy("https://cdn.discordapp.com" + file + "?" + SIGNATURE + "&width=5120&height=1440"));
    }

    @ParameterizedTest
    @CsvSource({
        "png, true", "apng, true", "gif, true", "webp, true", "avif, true", "GIF, true",
        "jpg, false", "jpeg, false", "jfif, false", "bmp, false", "tif, false", "tiff, false", "heic, false", "heif, false",
        "mp4, false", "m4v, false", "webm, false", "mov, false"
    })
    void asksForAnAnimatedCopyOnlyWhereTheFormatCanMove(String extension, boolean animated) {
        assertEquals(PROXY + FILE + "a." + extension + "?" + SIGNATURE + "&" + WEBP + (animated ? "&animated=true" : ""),
                ChatUrls.copy(CDN + FILE + "a." + extension + "?" + SIGNATURE));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        SIGNATURE,
        SIGNATURE + "&",
        SIGNATURE + "&=&format=webp&quality=lossless",
        SIGNATURE + "&format=png&format=jpeg&animated=false",
        "size=4096&" + SIGNATURE + "&size=4096",
        SIGNATURE + "&%66ormat=png&%77idth=9999",
        SIGNATURE + "&ex=ffffffff&is=0&hm=0",
        "ex=&ex=../x&hm=zz&" + SIGNATURE,
        "&&" + SIGNATURE + "&url=https://evil.example/a.png",
        SIGNATURE + "#&format=png"
    })
    void keepsOnlyTheSignatureOfTheOriginalQuery(String query) {
        String url = CDN + FILE + "a.jpg?" + query;
        assertEquals(PROXY + FILE + "a.jpg?" + SIGNATURE + "&" + WEBP, ChatUrls.copy(url));
        assertEquals(PROXY + FILE + "a.jpg?" + SIGNATURE + "&" + WEBP, ChatUrls.unsizedCopy(url));
    }

    @ParameterizedTest
    @CsvSource({
        "5120, 1440, 512, 144",
        "1440, 5120, 144, 512",
        "3840, 2160, 512, 288",
        "1920, 1080, 512, 288",
        "1366, 768, 512, 288",
        "1000, 333, 512, 170",
        "4096, 4096, 512, 512",
        "513, 513, 512, 512",
        "513, 1, 512, 1",
        "99999, 99999, 512, 512",
        "99999, 1, 512, 1",
        "1, 99999, 1, 512",
        "10000, 9, 512, 1",
        "512, 512, 512, 512",
        "512, 1, 512, 1",
        "511, 300, 511, 300",
        "64, 32, 64, 32",
        "1, 1, 1, 1"
    })
    void sizesTheCopyInProportionAndNeverLargerThanTheOriginal(int width, int height, int copyWidth, int copyHeight) {
        for (String host : new String[] {CDN, PROXY}) {
            for (String name : new String[] {"a.jpg", "a.mp4"}) {
                String url = host + FILE + name + "?" + SIGNATURE + "&width=" + width + "&height=" + height;
                assertEquals(new ChatUrls.Dimensions(width, height), ChatUrls.dimensions(url));
                assertEquals(PROXY + FILE + name + "?" + SIGNATURE + "&" + WEBP + "&width=" + copyWidth + "&height=" + copyHeight, ChatUrls.copy(url));
                assertEquals(PROXY + FILE + name + "?" + SIGNATURE + "&" + WEBP, ChatUrls.unsizedCopy(url));
            }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "width=800&height=400&" + SIGNATURE,
        "height=400&" + SIGNATURE + "&width=800",
        SIGNATURE + "&&width=800&height=400&",
        SIGNATURE + "&=&format=png&quality=lossless&width=800&height=400&animated=false",
        SIGNATURE + "&width=800&height=400&%77idth=9&maxwidth=9&Width=9"
    })
    void readsTheSizeAnywhereInTheQuery(String query) {
        String url = CDN + FILE + "a.gif?" + query;
        assertEquals(new ChatUrls.Dimensions(800, 400), ChatUrls.dimensions(url));
        assertEquals(PROXY + FILE + "a.gif?" + SIGNATURE + "&" + WEBP + "&width=512&height=256&animated=true", ChatUrls.copy(url));
        assertEquals(PROXY + FILE + "a.gif?" + SIGNATURE + "&" + WEBP + "&animated=true", ChatUrls.unsizedCopy(url));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "",
        "&width=800",
        "&height=400",
        "&width=&height=400",
        "&width=800&height=",
        "&width&height",
        "&width=0&height=400",
        "&width=800&height=0",
        "&width=0&height=0",
        "&width=-800&height=400",
        "&width=+800&height=400",
        "&width=0800&height=400",
        "&width=800.5&height=400",
        "&width=8e2&height=400",
        "&width=0x320&height=400",
        "&width=800px&height=400",
        "&width=%38%30%30&height=400",
        "&width=100000&height=400",
        "&width=800&height=2147483648",
        "&width=99999999999999999999999999&height=400",
        "&width=800&width=800&height=400",
        "&width=800&height=400&height=1",
        "&width=800&height=400&width=",
        "&width=x&width=800&height=400",
        "&%77idth=800&height=400",
        "&WIDTH=800&HEIGHT=400",
        "#&width=800&height=400"
    })
    void leavesOutASizeThatIsNotClear(String size) {
        String url = CDN + FILE + "a.png?" + SIGNATURE + size;
        String unsized = PROXY + FILE + "a.png?" + SIGNATURE + "&" + WEBP + "&animated=true";
        assertNull(ChatUrls.dimensions(url));
        assertEquals(unsized, ChatUrls.copy(url));
        assertEquals(unsized, ChatUrls.unsizedCopy(url));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {
        CDN + FILE + "notes.txt?width=800&height=400",
        CDN + "/stickers/749054660769218631.png?width=800&height=400",
        CDN + "/embed/avatars/0.png?width=800&height=400",
        "https://images-ext-1.discordapp.net/external/AbC-123_x/https/example.com/cat.png?width=800&height=400",
        "https://media.tenor.com/AbC-123_x/cat.gif?width=800&height=400",
        "http://cdn.discordapp.com/attachments/1/2/a.png?width=800&height=400",
        "https://user@cdn.discordapp.com/attachments/1/2/a.png?width=800&height=400",
        "https://cdn.discordapp.com.evil.example/attachments/1/2/a.png?width=800&height=400",
        "https://evil.example/attachments/1/2/a.png?width=800&height=400"
    })
    void readsNoSizeFromAnythingElse(String url) {
        assertNull(ChatUrls.dimensions(url));
        assertNull(ChatUrls.copy(url));
        assertNull(ChatUrls.unsizedCopy(url));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "?", "?size=400", "#ex=1"})
    void copiesAnUnsignedAttachmentWithoutASignature(String suffix) {
        assertEquals(PROXY + FILE + "a.jpg?" + WEBP, ChatUrls.copy(CDN + FILE + "a.jpg" + suffix));
    }

    @ParameterizedTest
    @ValueSource(strings = {"my%20base%20%231.jpg", "caf%C3%A9.jpg", "100%25.jpg", "a+b&c=d.jpg", "a%3Fformat=png.jpg", "cat.gif.jpg", "photo.JPG"})
    void keepsTheRawFileNameInTheCopy(String name) {
        assertEquals(PROXY + FILE + name + "?" + SIGNATURE + "&" + WEBP, ChatUrls.copy(CDN + FILE + name + "?" + SIGNATURE));
    }

    @ParameterizedTest
    @ValueSource(strings = {"a.png", "a.jpg", "a.mp4", "a.png?width=5120&height=1440", "a.mp4?width=99999&height=1"})
    void copyIsItselfAllowedAndStable(String file) {
        String url = "https://CDN.DiscordApp.com" + FILE + file + (file.contains("?") ? "&" : "?") + SIGNATURE;
        String copy = ChatUrls.copy(url);
        assertTrue(ChatUrls.media(copy));
        assertEquals(copy, ChatUrls.copy(copy));
        assertEquals(ChatUrls.unsizedCopy(url), ChatUrls.unsizedCopy(copy));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {
        CDN + FILE + "notes.txt",
        CDN + FILE + "notes.txt?name=cat.png",
        CDN + FILE + "cat.png.zip",
        CDN + FILE + "png",
        CDN + "/emojis/41771983429993937.png",
        CDN + "/stickers/749054660769218631.gif",
        CDN + "/embed/avatars/0.png",
        CDN + "/attachments/1/2/%2e%2e/a.png",
        CDN + "/attachments/1/2/..%2fa.png",
        CDN + "/attachments/1/2/a%2Fb.png",
        PROXIED,
        "https://media.tenor.com/AbC-123_x/cat-dance.gif",
        "https://static.klipy.com/attachments/1/2/a.png",
        "https://images-ext-1.discordapp.net/attachments/1/2/a.png",
        "http://cdn.discordapp.com/attachments/1/2/a.png",
        "https://cdn.discordapp.com:443/attachments/1/2/a.png",
        "https://user@cdn.discordapp.com/attachments/1/2/a.png",
        "https://cdn.discordapp.com@evil.example/attachments/1/2/a.png",
        "https://cdn.discordapp.com.evil.example/attachments/1/2/a.png",
        "https://cdn.discordapp.com./attachments/1/2/a.png",
        "https://media.discordapp.com/attachments/1/2/a.png",
        "https://cdn.discordapp.net/attachments/1/2/a.png",
        "https://evilmedia.discordapp.net/attachments/1/2/a.png",
        "https://sub.media.discordapp.net/attachments/1/2/a.png",
        "https://evil.example/attachments/1/2/a.png?u=https://cdn.discordapp.com/attachments/1/2/a.png"
    })
    void makesNoCopyOfAnythingElse(String url) {
        assertNull(ChatUrls.copy(url));
        assertNull(ChatUrls.unsizedCopy(url));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {
        CDN + FILE + "clip.mp4.png",
        CDN + FILE + "cat.gif?name=clip.mp4",
        CDN + FILE + "mp4",
        "http://cdn.discordapp.com/attachments/1/2/clip.mp4",
        "https://user@cdn.discordapp.com/attachments/1/2/clip.mp4",
        "https://cdn.discordapp.com.evil.example/attachments/1/2/clip.mp4",
        "https://media1.tenor.com/m/AbC-123_x/cat-dance.mp4",
        "https://images-ext-1.discordapp.net/external/AbC-123_x/https/example.com/cat.mp4"
    })
    void rejectsOtherLinksAsVideos(String url) {
        assertFalse(ChatUrls.video(url));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "https://static.klipy.com/ii/" + HASH + "/a8/02/rlqd4IQIW7XT3N4WvhT.webp",
        "https://Static.KLIPY.com/ii/a.gif",
        "https://media.klipy.com/a.gif?x=1"
    })
    void recognisesKlipy(String url) {
        assertTrue(ChatUrls.klipy(url));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {
        "https://klipy.com/a.gif",
        "https://evilklipy.com/a.gif",
        "https://static.evilklipy.com/a.gif",
        "https://static.klipy.com.evil.example/a.gif",
        "https://static.klipy.com@evil.example/a.gif",
        "https://user@static.klipy.com/a.gif",
        "https://static.klipy.com:443/a.gif",
        "http://static.klipy.com/a.gif",
        "https://media.tenor.com/static.klipy.com/a.gif",
        "https://images-ext-1.discordapp.net/external/a/https/static.klipy.com/a.gif",
        CDN + FILE + "static.klipy.com.gif"
    })
    void rejectsOtherLinksAsKlipy(String url) {
        assertFalse(ChatUrls.klipy(url));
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
        assertFalse(ChatUrls.image(url), "image");
        assertFalse(ChatUrls.video(url), "video");
        assertFalse(ChatUrls.klipy(url), "klipy");
        assertNull(ChatUrls.copy(url), "copy");
        assertNull(ChatUrls.unsizedCopy(url), "unsized copy");
        assertNull(ChatUrls.dimensions(url), "dimensions");
    }
}
