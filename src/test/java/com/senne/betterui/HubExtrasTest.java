package com.senne.betterui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.senne.betterui.HubExtras.ChunkCost;
import com.senne.betterui.HubExtras.Community;
import com.senne.betterui.HubExtras.Kind;
import com.senne.betterui.HubExtras.Milestone;
import com.senne.betterui.HubExtras.Parts;
import com.senne.betterui.HubExtras.Stack;
import com.senne.betterui.HubExtras.Subject;
import com.senne.betterui.HubExtras.UnlockIcon;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class HubExtrasTest {
    private static final String STONE = "{\"kind\":\"block\",\"id\":\"minecraft:stone\"}";
    private static final String HOME = "{\"x\":1,\"z\":2,\"dimension\":\"minecraft:overworld\",\"ms\":0.5}";
    private static final String DIAMOND = "{\"id\":\"minecraft:diamond\",\"count\":3}";

    @Test
    void readsEverythingANewServerSends() {
        JsonObject challenge = json("""
                {"title":"Mine 64 stone","target":64,"subjects":[{"kind":"block","id":"minecraft:stone"},
                {"kind":"item","id":"ae2:certus_quartz_crystal"}]}""");
        JsonObject finding = json("""
                {"name":"Zombie","subject":{"kind":"entity","id":"minecraft:zombie"},"count":12}""");
        JsonObject step = json("""
                {"name":"Swiftness","kind":"potion","id":"minecraft:swiftness"}""");
        JsonObject leveling = json("""
                {"resetIn":15600,"milestones":[{"level":10,"rewards":["Sparkle trail","$5.00"]},{"level":15,"rewards":[]}]}""");
        JsonObject events = json("""
                {"community":{"points":340,"goal":300},"scorers":7}""");
        JsonObject reward = json("""
                {"value":"$25.00, 3x Diamond","parts":{"coins":2500,"xp":100,"items":[{"id":"minecraft:diamond","count":3}]}}""");
        JsonObject lagwatch = json("""
                {"findingsAge":120,"summaryAge":0,"chunkCount":130,"chunks":[
                {"x":-12,"z":40,"dimension":"minecraft:the_nether","ms":1.25},{"x":0,"z":0,"dimension":"minecraft:overworld","ms":0}]}""");

        assertEquals(List.of(subject(Kind.BLOCK, "minecraft:stone"), subject(Kind.ITEM, "ae2:certus_quartz_crystal")),
                HubExtras.subjects(challenge));
        assertEquals(Optional.of(subject(Kind.ENTITY, "minecraft:zombie")), HubExtras.subject(finding));
        assertEquals(OptionalLong.of(12), HubExtras.whole(finding, "count"));
        assertEquals(Optional.of(subject(Kind.POTION, "minecraft:swiftness")), HubExtras.step(step));
        assertEquals(List.of(new Milestone(10, List.of("Sparkle trail", "$5.00")), new Milestone(15, List.of())),
                HubExtras.milestones(leveling));
        assertEquals(OptionalLong.of(15_600), HubExtras.whole(leveling, "resetIn"));
        assertEquals(Optional.of(new Community(340, 300)), HubExtras.community(events));
        assertEquals(OptionalLong.of(7), HubExtras.whole(events, "scorers"));
        assertEquals(Optional.of(new Parts(2500, 100, List.of(new Stack(id("minecraft:diamond"), 3)))), HubExtras.parts(reward));
        assertEquals(Optional.of(List.of(new ChunkCost("minecraft:the_nether", -12, 40, 1.25),
                new ChunkCost("minecraft:overworld", 0, 0, 0))), HubExtras.chunks(lagwatch));
        assertEquals(OptionalLong.of(120), HubExtras.whole(lagwatch, "findingsAge"));
        assertEquals(OptionalLong.of(0), HubExtras.whole(lagwatch, "summaryAge"));
        assertEquals(OptionalLong.of(130), HubExtras.whole(lagwatch, "chunkCount"));
    }

    @Test
    void isEmptyWithTheDataOfAnOlderServer() {
        assertNothing(null);
        assertNothing(new JsonObject());
        assertNothing(json("""
                {"id":"mine","title":"Mine 64 stone","target":64,"nextUnlock":"Level 10: $5.00","name":"Zombie","value":"3.10 ms",
                "x":1,"y":2,"z":3,"dimension":"minecraft:overworld","goal":20,"top":[],"rewards":[],"findings":[]}"""));
    }

    @ParameterizedTest
    @ValueSource(strings = {"null", "true", "7", "\"text\"", "{}", "[7, null, \"text\", [], {}]"})
    void isEmptyWithAnotherTypeInEveryField(String value) {
        assertNothing(json("""
                {"subjects":%1$s,"subject":%1$s,"kind":%1$s,"id":%1$s,"milestones":%1$s,"community":%1$s,"parts":%1$s,"chunks":%1$s}"""
                .formatted(value)));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "{\"kind\":\"fluid\",\"id\":\"minecraft:water\"}", "{\"kind\":\"ITEM\",\"id\":\"minecraft:stone\"}",
        "{\"kind\":\" item\",\"id\":\"minecraft:stone\"}", "{\"kind\":1,\"id\":\"minecraft:stone\"}",
        "{\"id\":\"minecraft:stone\"}", "{\"kind\":\"item\"}", "{\"kind\":\"item\",\"id\":null}", "{\"kind\":\"item\",\"id\":7}",
        "{\"kind\":\"item\",\"id\":\"\"}", "{\"kind\":\"item\",\"id\":\":\"}", "{\"kind\":\"item\",\"id\":\"minecraft:\"}",
        "{\"kind\":\"item\",\"id\":\"#minecraft:logs\"}", "{\"kind\":\"item\",\"id\":\"Iron Ore\"}",
        "{\"kind\":\"item\",\"id\":\"a:b:c\"}", "{\"kind\":\"item\",\"id\":[\"minecraft:stone\"]}"})
    void dropsOnlyABadSubject(String bad) {
        assertEquals(Optional.empty(), HubExtras.step(json(bad)));
        assertEquals(Optional.empty(), HubExtras.subject(json("{\"subject\":" + bad + "}")));
        assertEquals(List.of(subject(Kind.BLOCK, "minecraft:stone")),
                HubExtras.subjects(json("{\"subjects\":[" + bad + ",null," + STONE + "]}")));
    }

    @Test
    void limitsTheSubjectsAndTheirIds() {
        String many = IntStream.range(0, 6).mapToObj(i -> "{\"kind\":\"item\",\"id\":\"test:item_" + i + "\"}")
                .collect(Collectors.joining(","));
        List<Subject> firstFour = IntStream.range(0, 4).mapToObj(i -> subject(Kind.ITEM, "test:item_" + i)).toList();
        String longest = "test:" + "a".repeat(123);

        assertEquals(firstFour, HubExtras.subjects(json("{\"subjects\":[" + many + "]}")));
        assertEquals(firstFour, HubExtras.subjects(json("{\"subjects\":[{\"kind\":\"fluid\"}," + many + "]}")));
        assertEquals(Optional.of(subject(Kind.ITEM, longest)), HubExtras.step(json("{\"kind\":\"item\",\"id\":\"" + longest + "\"}")));
        assertEquals(Optional.empty(), HubExtras.step(json("{\"kind\":\"item\",\"id\":\"" + longest + "a\"}")));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "{\"rewards\":[]}", "{\"level\":10}", "{\"level\":10,\"rewards\":null}", "{\"level\":10,\"rewards\":\"$5.00\"}",
        "{\"level\":0,\"rewards\":[]}", "{\"level\":-5,\"rewards\":[]}", "{\"level\":10.5,\"rewards\":[]}",
        "{\"level\":\"10\",\"rewards\":[]}", "{\"level\":2147483648,\"rewards\":[]}", "{\"level\":1e999999999,\"rewards\":[]}",
        "{\"level\":10,\"rewards\":[\"$5.00\",null]}", "{\"level\":10,\"rewards\":[5]}", "{\"level\":10,\"rewards\":[\" \"]}",
        "{\"level\":10,\"rewards\":[{}]}"})
    void dropsOnlyABadMilestone(String bad) {
        assertEquals(List.of(new Milestone(20, List.of("+1 homes"))),
                HubExtras.milestones(json("{\"milestones\":[" + bad + ",{\"level\":20,\"rewards\":[\"+1 homes\"]}]}")));
    }

    @Test
    void limitsTheMilestonesAndTheirRewards() {
        String longest = "a".repeat(256);
        String texts = "\"" + longest + "\"" + ",\"$1.00\"".repeat(9);
        String many = IntStream.rangeClosed(1, 6).mapToObj(level -> "{\"level\":" + level + ",\"rewards\":[" + texts + "]}")
                .collect(Collectors.joining(","));

        List<Milestone> milestones = HubExtras.milestones(json("{\"milestones\":[" + many + "]}"));

        assertEquals(List.of(1, 2, 3, 4), milestones.stream().map(Milestone::level).toList());
        assertEquals(8, milestones.getFirst().rewards().size());
        assertEquals(longest, milestones.getFirst().rewards().getFirst());
        assertEquals(List.of(), HubExtras.milestones(json("{\"milestones\":[{\"level\":1,\"rewards\":[\"" + longest + "a\"]}]}")));
    }

    @Test
    void readsTheIconOfTheFirstReward() {
        assertEquals(List.of(new Milestone(10, List.of("Flame badge", "$5.00"), Optional.of(new UnlockIcon("BADGE", "★", 0xFFAA00, ""))),
                new Milestone(15, List.of("Sparkle trail"), Optional.of(new UnlockIcon("TRAIL", "", 0, "minecraft:end_rod"))),
                new Milestone(20, List.of("$10.00"), Optional.of(new UnlockIcon("COINS", "", 0, "")))),
                HubExtras.milestones(json("""
                {"milestones":[{"level":10,"rewards":["Flame badge","$5.00"],"icon":{"kind":"BADGE","text":"★","color":16755200}},
                {"level":15,"rewards":["Sparkle trail"],"icon":{"kind":"TRAIL","resourceId":"minecraft:end_rod"}},
                {"level":20,"rewards":["$10.00"],"icon":{"kind":"COINS"}}]}""")));
    }

    @Test
    void keepsMilestonesWithoutAnIconEqualToTheOldOnes() {
        Milestone old = new Milestone(10, List.of("$5.00"));

        assertEquals(Optional.empty(), old.icon());
        assertEquals(List.of(old), HubExtras.milestones(json("{\"milestones\":[{\"level\":10,\"rewards\":[\"$5.00\"]}]}")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"TITLE", "BADGE", "NAME_GRADIENT", "TRAIL", "JOIN_MESSAGE", "LEAVE_MESSAGE", "DEATH_MESSAGE",
        "LEVEL_UP_EFFECT", "COINS"})
    void readsEveryKindWithoutDetails(String kind) {
        assertEquals(Optional.of(new UnlockIcon(kind, "", 0, "")), icon("{\"kind\":\"" + kind + "\"}"));
    }

    @Test
    void readsOnlyTheDetailsOfTheKind() {
        String details = ",\"text\":\"{player} left\",\"color\":-1,\"resourceId\":\"minecraft:flame\"}";

        assertEquals(Optional.of(new UnlockIcon("LEAVE_MESSAGE", "", 0, "")), icon("{\"kind\":\"LEAVE_MESSAGE\"" + details));
        assertEquals(Optional.of(new UnlockIcon("LEVEL_UP_EFFECT", "", 0, "minecraft:flame")),
                icon("{\"kind\":\"LEVEL_UP_EFFECT\"" + details));
        assertEquals(Optional.of(new UnlockIcon("BADGE", "A", 0, "")),
                icon("{\"kind\":\"BADGE\",\"text\":\"A\",\"resourceId\":\"minecraft:flame\"}"));
        assertEquals(Optional.of(new UnlockIcon("BADGE", "", 255, "")), icon("{\"kind\":\"BADGE\",\"color\":255}"));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "null", "true", "7", "\"BADGE\"", "[]", "{}", "{\"kind\":null}", "{\"kind\":1}", "{\"kind\":[\"BADGE\"]}",
        "{\"kind\":\"\"}", "{\"kind\":\"badge\"}", "{\"kind\":\" BADGE\"}", "{\"kind\":\"PET\"}", "{\"text\":\"A\",\"color\":1}",
        "{\"kind\":\"BADGE\",\"text\":null}", "{\"kind\":\"BADGE\",\"text\":5}", "{\"kind\":\"BADGE\",\"text\":\" \"}",
        "{\"kind\":\"BADGE\",\"text\":\"ABCDE\"}", "{\"kind\":\"BADGE\",\"text\":\"A\\n\"}",
        "{\"kind\":\"BADGE\",\"text\":\"\\u00A7kA\"}", "{\"kind\":\"BADGE\",\"text\":\"\\uD83D\"}",
        "{\"kind\":\"BADGE\",\"text\":\"A\",\"color\":-1}", "{\"kind\":\"BADGE\",\"text\":\"A\",\"color\":16777216}",
        "{\"kind\":\"BADGE\",\"text\":\"A\",\"color\":1.5}", "{\"kind\":\"BADGE\",\"text\":\"A\",\"color\":\"#FFAA00\"}",
        "{\"kind\":\"BADGE\",\"text\":\"A\",\"color\":1e999999999}", "{\"kind\":\"BADGE\",\"text\":\"A\",\"color\":[1]}",
        "{\"kind\":\"TRAIL\",\"resourceId\":null}", "{\"kind\":\"TRAIL\",\"resourceId\":\"\"}",
        "{\"kind\":\"TRAIL\",\"resourceId\":\"end_rod\"}", "{\"kind\":\"TRAIL\",\"resourceId\":\":end_rod\"}",
        "{\"kind\":\"TRAIL\",\"resourceId\":\"minecraft:\"}", "{\"kind\":\"LEVEL_UP_EFFECT\",\"resourceId\":\"Bad Id\"}"})
    void dropsOnlyABadIcon(String bad) {
        assertEquals(List.of(new Milestone(10, List.of("$5.00")), new Milestone(20, List.of())), HubExtras.milestones(json(
                "{\"milestones\":[{\"level\":10,\"rewards\":[\"$5.00\"],\"icon\":" + bad + "},{\"level\":20,\"rewards\":[]}]}")));
    }

    @Test
    void limitsTheDetailsOfAnIcon() {
        String fire = "\uD83D\uDD25";
        String longest = "test:" + "a".repeat(123);

        assertEquals(Optional.of(new UnlockIcon("BADGE", fire.repeat(4), 0xFFFFFF, "")),
                icon("{\"kind\":\"BADGE\",\"text\":\"" + fire.repeat(4) + "\",\"color\":16777215}"));
        assertEquals(Optional.empty(), icon("{\"kind\":\"BADGE\",\"text\":\"" + fire.repeat(5) + "\"}"));
        assertEquals(Optional.of(new UnlockIcon("BADGE", "\uE001", 0, "")), icon("{\"kind\":\"BADGE\",\"text\":\"\uE001\",\"color\":0}"));
        assertEquals(Optional.of(new UnlockIcon("TRAIL", "", 0, longest)), icon("{\"kind\":\"TRAIL\",\"resourceId\":\"" + longest + "\"}"));
        assertEquals(Optional.empty(), icon("{\"kind\":\"TRAIL\",\"resourceId\":\"" + longest + "a\"}"));
    }

    @ParameterizedTest
    @CsvSource({"0, 1, true", "2147483647, 2147483647, true", "5, 0, false", "5, -1, false", "-1, 5, false", "2147483648, 5, false",
        "5, 2147483648, false", "1.5, 5, false", "null, 5, false", "5, null, false", "'\"5\"', 5, false", "5, true, false"})
    void showsACommunityOnlyWithPointsAndAGoal(String points, String goal, boolean shown) {
        JsonObject events = json("{\"community\":{\"points\":" + points + ",\"goal\":" + goal + "}}");

        assertEquals(shown ? Optional.of(new Community(Integer.parseInt(points), Integer.parseInt(goal))) : Optional.empty(),
                HubExtras.community(events));
    }

    @Test
    void readsPartsThatAreNotAllSent() {
        List<Stack> diamonds = List.of(new Stack(id("minecraft:diamond"), 3));

        assertEquals(Optional.of(new Parts(2500, 0, List.of())), parts("{\"coins\":2500}"));
        assertEquals(Optional.of(new Parts(0, Long.MAX_VALUE, List.of())), parts("{\"xp\":9223372036854775807,\"items\":[]}"));
        assertEquals(Optional.of(new Parts(0, 0, diamonds)), parts("{\"items\":[" + DIAMOND + "]}"));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "{\"items\":[]}", "{\"coins\":0,\"xp\":0}", "{\"coins\":-1,\"items\":[%s]}", "{\"coins\":null,\"items\":[%s]}",
        "{\"coins\":2.5,\"items\":[%s]}", "{\"coins\":\"25\",\"items\":[%s]}", "{\"xp\":9223372036854775808,\"items\":[%s]}",
        "{\"coins\":5,\"items\":null}", "{\"coins\":5,\"items\":{}}", "{\"coins\":5,\"items\":[%s,null]}",
        "{\"coins\":5,\"items\":[%s,\"minecraft:stone\"]}", "{\"coins\":5,\"items\":[%s,{\"id\":\"minecraft:stone\"}]}",
        "{\"coins\":5,\"items\":[%s,{\"count\":1}]}", "{\"coins\":5,\"items\":[%s,{\"id\":\"Bad Id\",\"count\":1}]}",
        "{\"coins\":5,\"items\":[%s,{\"id\":\"minecraft:stone\",\"count\":0}]}",
        "{\"coins\":5,\"items\":[%s,{\"id\":\"minecraft:stone\",\"count\":2147483648}]}"})
    void neverShowsHalfAReward(String bad) {
        assertEquals(Optional.empty(), parts(bad.replace("%s", DIAMOND)));
    }

    @Test
    void dropsThePartsWithMoreThanEightItems() {
        assertEquals(8, parts("{\"items\":[" + DIAMOND + ("," + DIAMOND).repeat(7) + "]}").orElseThrow().items().size());
        assertEquals(Optional.empty(), parts("{\"coins\":5,\"items\":[" + DIAMOND + ("," + DIAMOND).repeat(8) + "]}"));
    }

    @Test
    void keepsNotScannedApartFromNothingFound() {
        assertEquals(Optional.empty(), HubExtras.chunks(json("{\"findings\":[]}")));
        assertEquals(Optional.of(List.of()), HubExtras.chunks(json("{\"chunks\":[],\"chunkCount\":0}")));
        assertEquals(Optional.empty(), HubExtras.chunks(json("{\"chunks\":[{\"x\":1}]}")));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "null", "[]", "{\"z\":2,\"dimension\":\"minecraft:overworld\",\"ms\":1}", "{\"x\":1,\"z\":2,\"ms\":1}",
        "{\"x\":1,\"z\":2,\"dimension\":\"minecraft:overworld\"}", "{\"x\":1,\"z\":2,\"dimension\":\"\",\"ms\":1}",
        "{\"x\":1,\"z\":2,\"dimension\":\"The End\",\"ms\":1}", "{\"x\":1.5,\"z\":2,\"dimension\":\"minecraft:overworld\",\"ms\":1}",
        "{\"x\":\"1\",\"z\":2,\"dimension\":\"minecraft:overworld\",\"ms\":1}",
        "{\"x\":1875000,\"z\":2,\"dimension\":\"minecraft:overworld\",\"ms\":1}",
        "{\"x\":1,\"z\":-1875001,\"dimension\":\"minecraft:overworld\",\"ms\":1}",
        "{\"x\":1,\"z\":4294967296,\"dimension\":\"minecraft:overworld\",\"ms\":1}",
        "{\"x\":1,\"z\":2,\"dimension\":\"minecraft:overworld\",\"ms\":-0.1}",
        "{\"x\":1,\"z\":2,\"dimension\":\"minecraft:overworld\",\"ms\":1e999}",
        "{\"x\":1,\"z\":2,\"dimension\":\"minecraft:overworld\",\"ms\":\"1\"}"})
    void dropsOnlyABadChunk(String bad) {
        assertEquals(Optional.of(List.of(new ChunkCost("minecraft:overworld", 1, 2, 0.5))),
                HubExtras.chunks(json("{\"chunks\":[" + bad + "," + HOME + "]}")));
    }

    @Test
    void limitsTheChunksInTheOrderOfTheServer() {
        String many = IntStream.range(0, 70).mapToObj(x -> HOME.replace("\"x\":1", "\"x\":" + (x - 1_875_000)))
                .collect(Collectors.joining(","));

        List<ChunkCost> chunks = HubExtras.chunks(json("{\"chunks\":[" + many + "]}")).orElseThrow();

        assertEquals(IntStream.range(-1_875_000, -1_874_936).boxed().toList(), chunks.stream().map(ChunkCost::x).toList());
    }

    @ParameterizedTest
    @CsvSource({"0, 0", "-0, 0", "12, 12", "12.0, 12", "1.5e3, 1500", "9223372036854775807, 9223372036854775807",
        "9223372036854775808, ", "-1, ", "0.5, ", "1e999999999, ", "1e-999999999, ", "1e99999999999, ", "true, ", "null, ",
        "'\"12\"', ", "[12], ", "{}, "})
    void readsAWholeNumberOfZeroOrMore(String sent, Long expected) {
        assertEquals(expected == null ? OptionalLong.empty() : OptionalLong.of(expected),
                HubExtras.whole(json("{\"count\":" + sent + "}"), "count"));
    }

    @Test
    void neverReadsANumberWithoutAnEnd() {
        JsonObject json = json("{\"long\":1" + "0".repeat(100_000) + "}");
        json.addProperty("nan", Double.NaN);
        json.addProperty("infinity", Double.POSITIVE_INFINITY);

        assertEquals(OptionalLong.empty(), HubExtras.whole(json, "long"));
        assertEquals(OptionalLong.empty(), HubExtras.whole(json, "nan"));
        assertEquals(OptionalLong.empty(), HubExtras.whole(json, "infinity"));
        assertEquals(OptionalLong.empty(), HubExtras.whole(json, "absent"));
        assertEquals(OptionalLong.empty(), HubExtras.whole(null, "long"));
    }

    private static void assertNothing(JsonObject json) {
        assertEquals(List.of(), HubExtras.subjects(json));
        assertEquals(Optional.empty(), HubExtras.subject(json));
        assertEquals(Optional.empty(), HubExtras.step(json));
        assertEquals(List.of(), HubExtras.milestones(json));
        assertEquals(Optional.empty(), HubExtras.community(json));
        assertEquals(Optional.empty(), HubExtras.parts(json));
        assertEquals(Optional.empty(), HubExtras.chunks(json));
        assertTrue(HubExtras.whole(json, "resetIn").isEmpty());
    }

    private static Optional<UnlockIcon> icon(String icon) {
        return HubExtras.milestones(json("{\"milestones\":[{\"level\":10,\"rewards\":[\"$5.00\"],\"icon\":" + icon + "}]}"))
                .getFirst().icon();
    }

    private static Optional<Parts> parts(String parts) {
        return HubExtras.parts(json("{\"value\":\"3x Diamond\",\"parts\":" + parts + "}"));
    }

    private static Subject subject(Kind kind, String id) {
        return new Subject(kind, id(id));
    }

    private static ResourceLocation id(String id) {
        return ResourceLocation.parse(id);
    }

    private static JsonObject json(String json) {
        return JsonParser.parseString(json).getAsJsonObject();
    }
}
