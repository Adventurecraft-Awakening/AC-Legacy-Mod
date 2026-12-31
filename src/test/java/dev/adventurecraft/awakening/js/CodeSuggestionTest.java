package dev.adventurecraft.awakening.js;

import dev.adventurecraft.awakening.dom.Style;
import dev.adventurecraft.awakening.js.ScopeInspector.Signature;
import dev.adventurecraft.awakening.script.SampleApi;
import dev.adventurecraft.awakening.script.Script;
import dev.adventurecraft.awakening.script.ScriptItem;
import dev.adventurecraft.awakening.script.ScriptVec3;
import dev.adventurecraft.awakening.text.LayoutFormatter;
import dev.adventurecraft.awakening.text.StyleSchema;
import dev.adventurecraft.awakening.text.TextLayout;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mozilla.javascript.Context;
import org.mozilla.javascript.EvaluatorException;
import org.mozilla.javascript.NativeJavaClass;
import org.mozilla.javascript.Scriptable;
import org.mozilla.javascript.ScriptableObject;
import org.mozilla.javascript.ast.ExpressionStatement;
import org.mozilla.javascript.ast.Name;
import org.mozilla.javascript.ast.PropertyGet;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.*;

/** In these tests, "|" is the cursor. */
class CodeSuggestionTest {

    private Context cx;
    private Scriptable global, chat;
    private final SampleApi world = new SampleApi();

    @BeforeEach
    void setUp() {
        this.cx = new Script.CustomContextFactory().enterContext();
        this.global = this.cx.initSafeStandardObjects(null, false);
        ScriptableObject.putProperty(this.global, "world", Context.javaToJS(this.world, this.global));
        this.run(this.global, """
            var hits = 0, arr = [1, 2], list = [{first: 1}], nothing = null;
            var obj = {alpha: 1, beta: {gamma: 2}, get trap() { hits++; return {inTrap: 1}; }, 'not a name': 1};
            var proxy = new Proxy({}, {
                get() { hits++; return {}; }, has() { hits++; return true; }, ownKeys() { hits++; return []; },
                getPrototypeOf() { hits++; return null; }, getOwnPropertyDescriptor() { hits++; }
            });
            var child = Object.create(proxy);
            function f(first, second) { hits++; return obj; }
            """);
        this.chat = this.cx.newObject(this.global);
        this.chat.setParentScope(this.global);
        this.run(this.chat, "var mine = {x: 1};");
    }

    @AfterEach
    void nothingRan() {
        assertEquals(0, this.world.calls);
        assertEquals(0, Context.toNumber(ScriptableObject.getProperty(this.global, "hits")));
        this.cx.close();
    }

    private Object run(Scriptable scope, String code) {
        return this.cx.evaluateString(scope, code, "test", 1, null);
    }

    private static CodeSite locate(String text) {
        int cursor = text.indexOf('|');
        String source = text.substring(0, cursor) + text.substring(cursor + 1);
        // On a thread without a context, like in the game.
        return CompletableFuture.supplyAsync(() -> CodeSite.locate(CodeTree.parse(source), cursor)).join();
    }

    private List<CodeSuggestion> suggest(String text) {
        CodeSite site = locate(text);
        var inspector = new ScopeInspector(this.cx, this.chat);
        var suggestions = CodeSuggestion.match(site, inspector.findMembers(site));
        for (CodeSuggestion suggestion : suggestions) {
            inspector.describe(suggestion.member()); // Must not run anything either.
        }
        return suggestions;
    }

    private List<String> names(String text) {
        return this.suggest(text).stream().map(CodeSuggestion::getText).toList();
    }

    private String describe(String text) {
        var description = this.describe(this.suggest(text).getFirst().member());
        return description.detail().text() + ScopeInspector.describeOverloads(description.overloads().size());
    }

    private ScopeInspector.Description describe(ScopeInspector.Member member) {
        return new ScopeInspector(this.cx, this.chat).describe(member);
    }

    private String signatures(String text) {
        CodeSite.Call call = locate(text).call();
        if (call == null) {
            return "no call";
        }
        List<Signature> signatures = new ScopeInspector(this.cx, this.chat).findSignatures(call.callee());
        return call.argument() + " " + signatures;
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "wo|", "x = wo|", "typeof wo|", "f(1, wo|)", "`x${wo|}`", "{ wo|", "wo|rld.spawn",
        // After the head of a statement, and after a block.
        "{ if (f()) wo|", "for (;;) wo|", "with (obj) wo|", "for (let x of wo|", "if (true) {} wo|",
        "function g() {} wo|", "if (true) /* a */ wo|", "++wo|", "{a: 1, b: wo|", "{a: 1, b: [wo|]}", "{a: 1, wo|}"
    })
    void suggestsNamesAnywhere(String text) {
        assertEquals("world", this.names(text).getFirst());
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "x = world.sp|", "world?.sp|", "world . sp|", "(world).sp|", "world.sp|awn('a')", "if (world.sp|) {}",
        "function g(a = world.sp|) {}", "function a() { world.sp|", "world./* a */sp|",
        "{a: 1, b: world.sp|", "{a: 1, b: f(world.sp|)}", "{ f(); world.sp|", "{ hits = world.sp|", "{ hits / world.sp|",
        "{f(a = world.sp|", "{f: function(a = world.sp|) {}}"
    })
    void suggestsMembersAnywhere(String text) {
        assertEquals(List.of("spawn"), this.names(text));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        // In text, comments and numbers.
        "'wo|'", "'wo|", "`wo|", "// wo|", "/* wo|", "/wo|/", "5.|",
        // Where no name can be, or it is a new or a whole one.
        "f() wo|", "if (true) f() wo|", "arr[0] wo|", "x = {} wo|", "x = function() {} wo|", "x = () => {} wo|",
        "a of wo|", "var wo|", "var /* a */ wo|", "arr++ wo|", "world|",
        "switch (a) wo|", "function g() wo|", "/a/g|", "1 # 2|",
        // Members of what isn't known, or what only running code would tell.
        ".wo|", "nothing.|", "undefined.|", "missing.|", "f().|", "obj.trap.|", "proxy.|", "child.|", "world.file.|",
        "world.broken.|", "world..|", "world.spawn('Pig'). .|", "world.spawn('Pig'). .x.|",
        "function g(world) { world.|", "world => world.|"
    })
    void suggestsNothing(String text) {
        assertEquals(List.of(), this.names(text));
    }

    @Test
    void knowsWhatCallsReturn() {
        assertEquals(List.of("health", "getHealth", "setHealth"), this.names("world.spawn('Pig', 1).hea|"));
        assertEquals(List.of("health", "getHealth", "setHealth"), this.names("world.findAll(5)[0].hea|"));
        assertEquals("push", this.names("world.findAll(5).pus|").getFirst());
        assertEquals("subtract", this.names("world.spawn('Pig').position.subt|").getFirst());
        assertEquals("toFixed", this.names("world.spawn('Pig').getHealth().toF|").getFirst());
        assertEquals("substring", this.names("world.getPlayer().getName().subst|").getFirst());
        assertEquals("health", this.names("world.getTarget().hea|").getFirst()); // It is null now.
    }

    @Test
    void knowsLiteralsAndBuiltIns() {
        assertEquals("push", this.names("arr.pus|").getFirst());
        assertEquals("substring", this.names("'abc'.substri|").getFirst());
        assertEquals("getFullYear", this.names("new Date().getFull|").getFirst());
        assertEquals("test", this.names("/a+/g.tes|").getFirst());
        assertEquals("Date", this.names("new Da|").getFirst());
        assertEquals(List.of("first"), this.names("list[0].fi|"));
        assertEquals(List.of("gamma"), this.names("obj['beta'].ga|"));
    }

    @Test
    void knowsNamesOfChatAndOfTheLine() {
        assertEquals("mine", this.names("mi|").getFirst());
        assertEquals("x", this.names("this.mine.|").getFirst());
        assertEquals("amount", this.names("function g(amount) { amo| }").getFirst());
        assertEquals("abc", this.names("var abc = 1; ab|").getFirst());
        assertFalse(this.names("foo./* a */barbaz; barb|").contains("barbaz"));
    }

    @Test
    void readsAnObjectAtTheStartAsOne() {
        assertEquals("abc", this.names("{abc: 1, b: 2}.a|").getFirst());
        assertEquals(List.of(), this.names("{abc: 1, b: ab|"));
        assertEquals("1 [(first, second)]", this.signatures("{a: 1, b: f(1, |"));
        assertEquals("1 [(first, second)]", this.signatures("{g(a = f(1, |"));
    }

    @Test
    void sortsTheBestFirst() {
        assertEquals(List.of("alpha", "beta", "trap"), this.names("obj.|").subList(0, 3));
        assertEquals("arr", this.names("ar|").getFirst());
        assertTrue(this.names("obj.|").stream().noneMatch(name -> name.startsWith("__")));
        assertTrue(this.names("obj.__|").contains("__defineGetter__"));
        assertFalse(this.names("world.|").contains("wait"));
    }

    @Test
    void matchesFromTheStartOfWords() {
        this.run(this.global, "var Item, lastItemUsed, whiteItem, hitEntity, last_item, Mp3item, iTem, item, BIGITEM, UIItem;");
        assertEquals(
            List.of("item", "Item", "iTem", "last_item", "lastItemUsed", "Mp3item", "UIItem", "whiteItem"),
            this.names("item|").stream().sorted(String.CASE_INSENSITIVE_ORDER).toList());
        assertEquals("item", this.names("item|").getFirst());
        assertEquals("Item", this.names("Item|").getFirst());

        CodeSuggestion white = this.suggest("item|").stream().filter(s -> s.getText().equals("whiteItem")).findFirst()
            .orElseThrow();
        assertEquals("Item", white.getText().substring(white.matchStart(), white.matchEnd()));
    }

    @Test
    void replacesTheWholeWord() {
        var range = this.suggest("f(world.sp|awn)").getFirst().getRange();
        assertEquals(8, range.getStart());
        assertEquals(13, range.getEnd());
    }

    @Test
    void describesMembers() {
        assertEquals("20", this.describe("world.player.healt|"));
        assertEquals("\"Bob\"", this.describe("world.player.nam|"));
        assertEquals("ƒ(String type): Entity (+1)", this.describe("world.spaw|"));
        assertEquals("ƒ(double): Entity[]", this.describe("world.findA|"));
        assertEquals("", this.describe("world.broke|"));
        assertEquals("", this.describe("world.player.name.__prot|"));
        var function = this.describe(new ScopeInspector.Member("f", 1, this.global, false));
        assertEquals("ƒ(first, second)", function.detail().getString());
        assertEquals("[2 items]", this.describe("ar|"));
        assertEquals("null", this.describe("nothin|"));
        assertEquals("", this.describe("obj.tra|"));
        assertEquals("{1 keys}", this.describe("obj.bet|"));
        assertEquals("{4 keys}", this.describe("ob|"));
        Object count = this.run(this.global, "Object.getOwnPropertyNames(Math).length");
        assertEquals("{" + Context.toString(count) + " members}", this.describe("Mat|"));
        // Without an instance, the type.
        assertEquals("int", this.describe("world.spawn('Pig').healt|"));
        assertEquals("ƒ(): int", this.describe("world.spawn('Pig').getHealt|"));
    }

    @Test
    void describesConstructorsWithoutRepeatingTheirName() {
        ScriptableObject.putProperty(this.global, "Vec3", new NativeJavaClass(this.global, ScriptVec3.class));
        this.run(this.global, """
            var Alias = Vec3;
            function enemy(name, health) {}
            enemy.prototype.hit = function() {};
            var Boss = function(name) {};
            Boss.prototype = Object.create(enemy.prototype);
            function Capital(first) {}
            var trapped = function(first) {};
            trapped.prototype = proxy;
            var arrow = first => 1;
            Object.defineProperty(arrow, 'prototype', {get() { hits++; return {}; }});
            var space = {};
            space.Boat = function(first) {};
            space.Boat.prototype.row = function() {};
            """);
        var type = this.describe(this.suggest("Vec|").getFirst().member());
        assertEquals("class(double value)", type.detail().getString());
        assertEquals(CodeColors.CLASS, type.nameColor());
        assertEquals("class Vec3(double value) (+1)", this.describe("Alia|"));
        assertEquals("class(name, health)", this.describe("enem|"));
        assertEquals("class(name)", this.describe("Bos|"));
        assertEquals("ƒ(first)", this.describe("Capita|"));
        assertEquals("ƒ(first)", this.describe("trappe|"));
        assertEquals("ƒ(first)", this.describe("arro|"));
        assertEquals("ƒ(first)", this.preview("arrow"));
        assertEquals("class(first)", this.describe("space.Boa|"));
        assertEquals("class(a0, a1)", this.describe("Prox|"));
        assertEquals("class(a0)", this.describe("Boolea|"));
        assertEquals("class Object(a0)", this.describe("obj.construct|"));
    }

    @Test
    void knowsHowToCallClassesOfJava() {
        ScriptableObject.putProperty(this.global, "Item", new NativeJavaClass(this.global, ScriptItem.class));
        String item = "[(int itemID), (int itemID, int quantity), (int itemID, int quantity, int damage)]";
        assertEquals("0 " + item, this.signatures("Item(|"));
        assertEquals("1 " + item, this.signatures("new Item(5, |"));
        assertEquals("class(int itemID) (+2)", this.describe("Ite|"));
        assertEquals("quantity", this.names("Item(5).quan|").getFirst());
        assertEquals(List.of("itemID", "getItemID", "setItemID"), this.names("Item(5).item|")); // Not "item" itself.

        var overloads = this.describe(this.suggest("Ite|").getFirst().member()).overloads();
        assertEquals(
            List.of("(int itemID)", "(int itemID, int quantity)", "(int itemID, int quantity, int damage)"),
            overloads.stream().map(TextLayout::text).toList());
    }

    @Test
    void describesNoMadeUpValues() {
        for (String text : List.of("world.findAll(5).lengt|", "[f()].lengt|", "`${f()}`.lengt|", "new Array(5).lengt|")) {
            assertEquals("length", this.names(text).getFirst(), text);
            assertEquals("", this.describe(text), text);
        }
        assertEquals("", this.describe("world.spawn('Pig').getName().empt|"));
        assertEquals("2", this.describe("arr.lengt|"));
        assertEquals("", this.describe("new Uint8Array(4).lengt|"));
        assertEquals(List.of(), this.names("new Uint8Array(4).length.|"));
        assertEquals("ƒ(a0)", this.describe("world.findAll(5).pus|"));
    }

    @Test
    void settersWithSeveralArgumentsMakeNoProperty() {
        assertEquals(List.of("getBlockID", "setBlockID"), this.names("world.blockI|"));
        assertEquals("false true", this.run(this.global, "('blockID' in world) + ' ' + ('title' in world)"));
    }

    private TextLayout coloredPreview(String code) {
        var expression = CodeSite.parseExpression(code);
        return expression == null ? null : new ScopeInspector(this.cx, this.chat).preview(expression);
    }

    private String preview(String code) {
        TextLayout text = this.coloredPreview(code);
        return text == null ? null : text.text();
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "[2 * 3, 7 / 2, 7 - 1, 7 % 4, 2 ** 10]", "[-1 >>> 28, -9 >> 1, 1 << 4, 6 & 3, 1 | 8, 5 ^ 1]",
        "[-(3), +'5', ~5, !arr, typeof obj]", "['a' + 1 + null, 1 + true]", "['b' > 'a', 2 <= 1, 1 < 2, 1 >= 2]",
        "[1 == '1', 1 != 2, 1 === '1', 1 !== 2, nothing == undefined, obj != null]",
        "[hits || 'none', hits && f(), nothing ?? 'none', hits ? f() : 'no']", "null ?? null",
        "'abc'[1]", "'abc'.slice(1)", "arr.join('-')", "Math.max(1, 5, 3)", "(3.14159).toFixed(2)", "parseInt('12px')",
        "obj.beta", "mine.x + 1", "world.width * 2", "world.player.name + '!'",
        "{a: Math.PI > 3, 'b c': {d: [1 + 1]}, 3: 'x', nothing}", " {} // empty", "{a: 1}.a + 1", "({__proto__: obj}).alpha"
    })
    void previewsWhatRunningGives(String code) {
        code = CodeSite.preferObject(code);
        assertEquals(this.result(code).toString(), this.coloredPreview(code).toString());
    }

    @ParameterizedTest
    @ValueSource(strings = {
        // Not one whole expression, or not worth showing.
        "", "2 *", "1; 2", "var a = 1", "({*", "5", "'a'", "true", "'a'.at(1)",
        // Would fail, take forever, or give something else each time.
        "nothing.x", "missing", "(1).toFixed(-5)", "10n ** 1000000000n", "'a'.repeat(1000000000)",
        "/(a+)+$/.test('aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa!')", "Math.random()",
        // Would change something.
        "f()", "hits = 5", "hits++", "delete obj.alpha", "arr.push(3)", "world.spawn('Pig')", "world.width = 3",
        "world.getBlockID(1, 2, 3)", "world.setTitle('a')",
        "new Date()", "[1].map(f)", "f.call()",
        // Would run code of the script.
        "({__proto__: proxy})", "({__proto__: child}).x", "obj.trap", "proxy.x", "proxy + 1", "child.x", "`${f()}`", "({a: f()})", "({...proxy})", "({[f()]: 1})",
        "({get a() { return f(); }}).a"
    })
    void previewsNothing(String code) {
        assertNull(this.preview(code));
        assertEquals("[1,2] 1 5", this.run(this.global, "JSON.stringify(arr) + ' ' + obj.alpha + ' ' + world.width"));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "{a: 1} | {a: 1}", "{a: 1, b: 2} | {a: 1, b: 2}", "{a: Math.pi} | {a: undefined}", "{} | {}",
        "{a: 1}; | 1", "{var q = 1; q + 1} | 2", "{a: 1; 5} | 5", "{a: 1}) + ({b: 2} | error"
    })
    void readsBracesAsAnObjectIfTheyCanBeOne(String code, String shown) {
        String script = CodeSite.preferObject(code);
        if (shown.equals("error")) {
            assertThrows(EvaluatorException.class, () -> this.result(script));
        }
        else {
            assertEquals(shown, this.result(script).text());
        }
    }

    @Test
    void previewRunsNoConversionsOrReplacedFunctions() {
        this.run(this.global, """
            var sly = {valueOf() { hits++; return 1; }, toString() { hits++; return 'a'; }};
            var slyArray = [sly], holes = [1, , 2];
            Object.defineProperty(slyArray, 1, {get() { hits++; return 1; }});
            Math.abs = function(x) { hits++; return x; };
            Math.floor = arr.push;
            var slyText = [1, 2];
            slyText.at = String.prototype.at;
            slyText.toString = sly.toString;
            """);
        for (String code : List.of(
            "sly + 1", "1 + sly", "-sly", "sly == 1", "arr[sly]", "'abc'.at(sly)", "slyArray.join()", "slyArray[1]",
            "holes.join()", "Math.abs(1)", "Math.floor(1)", "slyText.at(0)"
        )) {
            assertNull(this.preview(code), code);
        }
        assertEquals("false", this.preview("sly === 1"));
        assertEquals("false", this.preview("sly == null"));
    }

    @Test
    void previewRunsNothingThatBuiltInsLookUp() {
        this.run(this.global, """
            var spy = {get() { hits++; }};
            Object.defineProperty(arr, 'constructor', spy);
            Object.defineProperty(String.prototype, Symbol.split, spy);
            Object.defineProperty(String.prototype, Symbol.replace, spy);
            """);
        for (String code : List.of("arr.slice(1)", "'a,b'.split(',')", "'abc'.replace('b', 'x')")) {
            assertNull(this.preview(code), code);
        }
    }

    @Test
    void previewRunsNoConversionsOfText() {
        this.run(this.global, "function sly() { hits++; return 'sly'; } String.prototype[Symbol.toPrimitive] = sly;");
        for (String code : List.of(
            "'abc'.at(0) + 1", "world.player.name + '!'", "world.player.name == 'Bob'", "'Bob'.concat(world.player.name, 1)",
            "[world.player.name].join()"
        )) {
            assertNull(this.preview(code), code);
        }
        this.run(this.global, "delete String.prototype[Symbol.toPrimitive]; String.prototype.toString = sly;");
        assertNull(this.preview("'abc'.at(0) + 1"));
        assertEquals("\"Bob!\"", this.preview("world.player.name + '!'"));
    }

    @Test
    void previewRunsNoToString() {
        this.run(this.global, """
            function sly() { hits++; return 'sly'; }
            var error = new Error('bad'), date = new Date(0);
            error.toString = date.toString = sly;
            """);
        assertEquals("[Error, Date]", this.preview("[error, date]"));
    }

    @Test
    void previewsNoOtherVariableWithTheName() {
        this.run(this.global, "var shadowed = {outer: 1};");
        this.run(this.chat, "Object.defineProperty(this, 'shadowed', {get() { hits++; return {inner: 1}; }});");
        assertNull(this.preview("shadowed"));
        assertEquals(List.of(), this.names("shadowed.|"));
    }

    @Test
    void previewsNoHugeResults() {
        this.run(this.global, "var s = 'a'.repeat(1000), longer = s + 'a', chars = s.split('');");
        assertNotNull(this.preview("chars.join(s)"));
        assertNull(this.preview("chars.join(chars.join(s))"));
        assertNull(this.preview("longer.at(0)"));
        assertNull(this.preview("[longer].join()"));
        assertEquals("1001", this.preview("longer.length"));
    }

    @Test
    void previewIsOneShortLine() {
        assertEquals("ƒ(first, second)", this.preview("f"));
        assertEquals("\"a\\nb\"", this.preview("'a\\n' + 'b'"));
        this.run(this.global, "var long = 'ab'.repeat(5000);");
        assertTrue(this.preview("long + long").length() < 600);
        // Text of Java is wrapped, and has the same limit.
        String text = "ab".repeat(100);
        ScriptableObject.putProperty(this.global, "javaText",
            this.cx.getWrapFactory().wrapAsJavaObject(this.cx, this.global, text, String.class));
        assertEquals('"' + text + '"', this.preview("javaText"));
    }

    @Test
    void suggestsMembersOfCalculatedValues() {
        assertEquals("toFixed", this.names("(2 * 2).toF|").getFirst());
        assertEquals("substring", this.names("'a'.at(0).substri|").getFirst());
        assertEquals(List.of("gamma"), this.names("(nothing ?? obj.beta).ga|"));
    }

    private TextLayout result(String code) {
        return new ScopeInspector(this.cx, this.chat).describeResult(this.run(this.chat, code));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
        "[1, 'a', true, null, , undefined] | [1, \"a\", true, null, undefined, undefined]",
        "({a: 1, 'b c': {d: [2]}, 3: 'say \"hi\"'}) | {3: \"say \\\"hi\\\"\", a: 1, \"b c\": {d: [2]}}",
        "obj | {alpha: 1, beta: {gamma: 2}, trap: getter, \"not a name\": 1}",
        "[proxy] | [Proxy]",
        "[new Map()] | [Map]",
        "var r = Proxy.revocable({}, {}); r.revoke(); [r.proxy] | [Proxy]",
        "child | {}",
        "var a = {}; a.a = a | {a: [Circular]}",
        "var a = {}; a.b = [a, 1]; a | {b: [[Circular], 1]}",
        "var a = {b: 1}; [a, a] | [{b: 1}, {b: 1}]",
        "[world.pace] | [0.123]",
        "[[[[[1]]]]] | [[[[[1 items]]]]]",
        "[f] | [ƒ(first, second)]",
        "/a+/g | /a+/g",
        "new TypeError('bad') | TypeError: bad",
        "[world.player] | [Entity]",
        "world.hits | [1.5, \"a\", null]"
    })
    void showsResults(String code, String shown) {
        assertEquals(shown, this.result(code).text());
    }

    @Test
    void showsTheFieldsOfVectors() {
        this.run(this.chat, "var at = world.player.position; at.y = 2.5;");
        String fields = "{x: 1, y: 2.5, z: 3}";
        assertEquals("Vec3 " + fields, this.result("at").text());
        assertEquals("[" + fields + "]", this.result("[at]").text());
        assertEquals(this.result("at").toString(), this.coloredPreview("at").toString());
    }

    @Test
    void roundsNumbersInSuggestedVectors() {
        this.run(this.chat, "var at = world.player.position; at.x = 16.37616437800554; at.y = -0.0784;");
        String shown = this.describe("a|");
        assertEquals("Vec3 {x: 16.376, y: -0.078, z: 3}", shown);
        assertEquals("16.37616437800554", this.result("at.x").text());
    }

    @Test
    void showsObjectsWithAProxyAsPrototype() {
        this.run(this.global, """
            var odd = new Map();
            Object.setPrototypeOf(odd, new Proxy({}, {getPrototypeOf() { hits++; return Object.prototype; }}));
            hits = 0;
            """);
        assertEquals("[Map]", this.preview("[odd]"));
        assertEquals("Map", this.describe("od|"));
    }

    @Test
    void previewsGettersOfTheApi() {
        assertEquals("20", this.preview("world.getPlayer().getHealth()"));
        assertEquals("2", this.preview("world.getPlayer().getPosition().x * 2"));
    }

    @Test
    void roundsNumbersInPreviews() {
        this.run(this.chat, "var numbers = [1 / 3, {a: 2 / 3}, 0.01, 0.0014, -0.000123, 4e-20, 0, 1e300, 0 / 0];");
        assertEquals("[0.333, {a: 0.667}, 0.01, 1.4e-3, -1.23e-4, 4e-20, 0, 1e+300, NaN]", this.preview("numbers"));
        assertEquals("0.3333333333333333", this.preview("1 / 3"));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "obj.trap.inTrap", "proxy.x", "child.x.y", "f(1).alpha", "f().beta.gamma", "world.spawn('Pig').position.x",
        "arr[f()].x", "world.broken.x", "nope.x", "(f(), obj).alpha", "`${f()}`.length"
    })
    void coloringRunsNothing(String code) {
        var inspector = new ScopeInspector(this.cx, this.chat);
        CodeHighlighter.highlight(CodeTree.parse(code), inspector::colorOf, new LayoutFormatter(StyleSchema.DRAWN));
    }

    @Test
    void colorsPackagesOfJava() {
        // As with the option that allows Java in scripts.
        var inspector = new ScopeInspector(this.cx, this.cx.initStandardObjects(null, false));
        for (String code : List.of("java.l", "java.lang.String", "Packages.foo", "net.minecraft.script.ScriptVec3")) {
            var out = new LayoutFormatter(StyleSchema.DRAWN);
            CodeHighlighter.highlight(CodeTree.parse(code), inspector::colorOf, out);
            assertEquals(code, out.build().text());
        }
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
        "world.player | FUNCTION", "world.title | FUNCTION", "world.spawn('Pig').health | FUNCTION", "world.width | PROPERTY",
        "obj.trap | FUNCTION", "obj.alpha | PROPERTY", "obj.nope | NONE", "Math.PI | CONSTANT", "Math.abs | FUNCTION",
        "'a'.length | PROPERTY"
    })
    void colorsMembersByHowTheyAreStored(String code, String expected) {
        var colors = Map.of(
            "FUNCTION", CodeColors.FUNCTION, "PROPERTY", CodeColors.PROPERTY, "CONSTANT", CodeColors.CONSTANT, "NONE", 0);
        var get = (PropertyGet) ((ExpressionStatement) CodeTree.parse(code).root().getFirstChild()).getExpression();
        assertEquals(colors.get(expected), new ScopeInspector(this.cx, this.chat).colorOf(get.getProperty()));
    }

    @Test
    void codesInTextKeepTheColorOfTheText() {
        for (var text : List.of(this.result("['a§cb']"), this.coloredPreview("'a§c' + 'b'"))) {
            assertTrue(text.text().contains("\"a§cb\""));
            assertEquals(CodeColors.STRING, text.styles().get(text.spanAt(text.text().indexOf('b')), Style.COLOR));
        }
    }

    @Test
    void showsTextAndCodeInFull() {
        String longText = "ab\n".repeat(50);
        assertEquals('"' + longText + '"', this.result("'ab\\n'.repeat(50)").text());
        assertTrue(this.result("f").text().contains("hits++; return obj;"));
        assertTrue(this.result("new Date(0)").text().contains("1970"));
    }

    @Test
    void cutsLongResults() {
        String text = this.result("var many = []; for (var i = 0; i < 100000; i++) many.push({i: i}); many").text();
        assertTrue(text.endsWith(", {i: 127}, <...>]"), text);
        assertTrue(this.result("new Array(4294967295)").text().endsWith(", undefined, <...>]"));
        assertFalse(this.result("many.slice(0, 128)").text().contains("<...>"));
    }

    @Test
    void closesTheBracketsOfLongResults() {
        String text = this.result("""
            var row = [];
            for (var i = 0; i < 100; i++) row.push(i);
            ({a: [row, row, row, row, row, row, row, row]})
            """).text();
        assertTrue(text.endsWith(", <...>], <...>]}"), text);
        assertTrue(text.length() > 2000 && text.length() < 2100);
    }

    @Test
    void findsTheCall() {
        String spawn = "[(String type): Entity, (String type, double x): Entity]";
        assertEquals("0 " + spawn, this.signatures("world.spawn(|"));
        assertEquals("1 " + spawn, this.signatures("world.spawn('Pig', |)"));
        assertEquals("1 " + spawn, this.signatures("world.spawn(f(1, 2, [3, 4]), (5 + |"));
        assertEquals("0 [(first, second)]", this.signatures("world.spawn('Pig', f(|"));
        assertEquals("no call", this.signatures("world.spawn('Pig')|"));
        assertEquals("no call", this.signatures("if (|"));
        assertEquals("no call", this.signatures("f(1; |"));
        assertEquals("0 []", this.signatures("missing(|"));
    }

    @ParameterizedTest
    @CsvSource(delimiter = ';', quoteCharacter = '`', value = {
        "f(|; 0", "f(1 |, 2); 0", "f(1,| 2); 1", "f(1, |; 1", "f(1, |); 1", "f(1, typeof |; 1", "f(1, world.|, 3); 1",
        "f(a., world.|; 1", "f(a., |); 1", "f(1, [2, |; 1", "f(() => [1, |2]); 0", "f(() => 1, |2); 1",
        "f(1, () => { world.|; 1", "f(1, 'a, b|; 1", "f(1, /* a, */ |; 1", "f(1, /* a */ |); 1"
    })
    void findsTheArgument(String text, int argument) {
        CodeSite.Call call = locate(text).call();
        assertNotNull(call);
        assertEquals("f", call.name());
        assertEquals(argument, call.argument());
    }

    @ParameterizedTest
    @CsvSource(delimiter = ';', value = {
        "f(|; 0", "f( /* */ |; 0", "f(|); 0", "f(world.|; 1", "f((|; 1", "f(a|; 1", "f(a, |; 2", "f(a, |); 2",
        "f(a|, b, c); 3"
    })
    void countsTheArguments(String text, int count) {
        assertEquals(count, locate(text).call().count());
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "world.| + 1", "1 ? world.| : 2", "f(world.|, 2)", "for (var i = 0; i < world.|", "world /* a */ . |",
        "world.|[0]", "world.|; f()", "f(a., world.|", "'😀' + world.|"
    })
    void keepsWhatIsBeforeADotWithoutName(String text) {
        CodeSite site = locate(text);
        assertEquals(CodeSite.Kind.MEMBER, site.kind());
        assertEquals("world", assertInstanceOf(Name.class, site.receiver()).getIdentifier());
    }

    @Test
    void parsesScriptsThatRunLikeBefore() {
        for (String code : List.of("world.", "f(world.)")) {
            assertNull(CodeSite.parseExpression(code), code);
        }
    }

    @Test
    void parameterOfAFunctionIsNoArgument() {
        assertEquals("no call", this.signatures("function g(|amount) {}"));
        assertNull(locate("var a = 1; function {1n|").receiver()); // Rhino itself fails on this.
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
        "'a'.at( | String",
        "arr.push( | Array",
        "Array.of( | Array",
        "Math.max( | Math",
        "world.spawn( | SampleApi",
        "world.spawn('Pig').setHealth( | Entity",
        "world.findAll(5).push( | Entity[]",
        "f( | ``",
        "new Date( | ``",
        "obj.missing( | ``",
        "proxy.x( | ``"
    })
    void findsTheOwner(String code, String owner) {
        CodeSite.Call call = locate(code + "|").call();
        assertEquals(owner, new ScopeInspector(this.cx, this.chat).findOwner(call.callee()).name());
    }

    @Test
    void countsTheParametersOfBuiltIns() {
        assertEquals("0 [(a0)]", this.signatures("'a'.at(|"));
        assertEquals("1 [(a0, a1)]", this.signatures("Math.max(1, |"));
        assertEquals("2 [(a0, a1)]", this.signatures("Math.max(1, 2, |")); // Takes any number, but Rhino says 2.
        assertEquals("ƒ(a0)", this.describe("Math.ab|"));
    }
}
