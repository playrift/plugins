import { before, test } from 'node:test';
import assert from 'node:assert/strict';
import { spawnSync } from 'node:child_process';
import { cpSync, existsSync, mkdirSync, readFileSync, rmSync, writeFileSync } from 'node:fs';
import { dirname, join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';
import { Runtime } from '@playrift/ts2-web-runtime';
import { loadTs2Build } from '@playrift/ts2-test-kit';

const DEFAULT_UI_SOURCE = 'build/ts2-deps/rift.ui.default';
const WORLD_MAP_SOURCE = 'ui/worldmap';
const PHONE_BUILD = 'build/ts2-phone';
const PHONE_SOURCE = join(PHONE_BUILD, 'src');
const PHONE_DIST = join(PHONE_BUILD, 'dist');
const NO_PACKAGE = join(PHONE_BUILD, 'none');
const INVENTORY_SIZE = 'rift.ui.default:bag=28';

const PHONE = 'toplevel_mobile';
const DESKTOP = 'toplevel_resizable';
const WORLD_MAP = 'worldmap';
const CLOSE = 'worldmap_close';
const PHONE_TABS = [9, 10];
const COLLAPSE = 'Show Less';
const OPEN_A_PANEL = 'Logout';
const CHATBOX = 'chatbox';
const CHAT_LINES = 'chatbox_chatarea';
const CHAT_TABS = 'chatbox_controls';
const TOGGLE_CHATBOX = 'Toggle Chatbox';
const SWITCH_TAB = 'Switch tab';
const CHATBOX_OPEN = 'lib.lib.overlay.chatboxOpen';
const GAME_LINE = 'a game message';
const PUBLIC_LINE = 'hello public';
const GAME_TAB = { name: 'Game', button: 1, shows: GAME_LINE, hides: PUBLIC_LINE };
const PUBLIC_TAB = { name: 'Public', button: 2, shows: PUBLIC_LINE, hides: GAME_LINE };
const CHAT_TABS_TO_SELECT = [GAME_TAB, PUBLIC_TAB];

const THE_USERS_IPHONE = { name: '693x320 CSS at today\'s scale', width: 1044, height: 482, left: 74, right: 74, top: 0, bottom: 32 };
const SEVEN_PERCENT_SMALLER = { name: '693x320 CSS at the 7% smaller scale', width: 1120, height: 517, left: 79, right: 79, top: 0, bottom: 34 };
const PHONES = [THE_USERS_IPHONE, SEVEN_PERCENT_SMALLER];
const THE_MAP_BELOW_THE_CHAT_TAB_ROW = { x: 132, y: 34, width: 753, height: 400 };
const UNDER_THE_CHAT_TAB_ROW = 34;

let runtime;
const openSub = Runtime.prototype.openSub;
Runtime.prototype.openSub = function openSubKeepingTheRuntime(...args) {
  runtime = this;
  return openSub.apply(this, args);
};

const right = (bounds) => bounds.x + bounds.width;
const bottom = (bounds) => bounds.y + bounds.height;
const contains = (outer, inner) => inner.x >= outer.x && inner.y >= outer.y && right(inner) <= right(outer) && bottom(inner) <= bottom(outer);

function compilerScript() {
  const compilerEntry = fileURLToPath(import.meta.resolve('@playrift/ts2-compiler'));
  return join(dirname(compilerEntry), '..', 'bin', 'ts2.js');
}

function buildThePhoneFrameWithTheWorldMap() {
  assert.ok(existsSync(DEFAULT_UI_SOURCE), `${DEFAULT_UI_SOURCE} holds rift.ui.default's ts2 (Gradle's unpackTs2Dependencies)`);

  rmSync(PHONE_BUILD, { recursive: true, force: true });
  mkdirSync(NO_PACKAGE, { recursive: true });
  cpSync(DEFAULT_UI_SOURCE, PHONE_SOURCE, { recursive: true });
  rmSync(join(PHONE_SOURCE, 'ts2.packages.json'), { force: true });
  cpSync(WORLD_MAP_SOURCE, join(PHONE_SOURCE, 'worldmap'), { recursive: true });
  writeFileSync(join(PHONE_SOURCE, 'ts2.config.json'), JSON.stringify({
    externalTypes: ['./lib/game/config-params.d.ts2'],
    dependencies: { 'rift.ui.default': resolve(NO_PACKAGE) },
  }));

  const compiled = spawnSync(process.execPath, [
    compilerScript(), PHONE_SOURCE, '--stand-in-externals', '--out-dir', PHONE_DIST, '--quiet',
    '--stand-in-inventory-size', INVENTORY_SIZE,
  ], { encoding: 'utf8' });
  assert.equal(compiled.status, 0, `the phone frame and the world map compile together:\n${compiled.stderr}`);
}

function phoneClient(phone) {
  const sidebar = { shown: 1 };
  return {
    on_mobile: () => 1,
    sidebar_shown: () => sidebar.shown,
    sidebar_set_shown: (shown) => {
      sidebar.shown = shown === 0 ? 0 : 1;
    },
    safearea_minx_get: () => phone.left,
    safearea_miny_get: () => phone.top,
    safearea_maxx_get: () => phone.width - phone.right,
    safearea_maxy_get: () => phone.height - phone.bottom,
    worldmap_loaded_is: () => true,
  };
}

async function phoneFrame(phone) {
  const ui = await loadTs2Build(PHONE_DIST, { width: phone.width, height: phone.height, builtins: phoneClient(phone) });
  ui.open(PHONE);
  ui.cycles(5);
  for (const side of PHONE_TABS) ui.open(PHONE, `${PHONE}_side${side}`, 'logout');
  ui.cycles(5);
  return ui;
}

function openTheWorldMapFloating(ui, frame) {
  ui.open(frame, `${frame}_floater`, WORLD_MAP);
  ui.cycles(5);
}

function press(ui, option) {
  ui.find(PHONE, { option }).option(1);
  ui.cycles(5);
}

function theMap(ui) {
  const close = ui.component(WORLD_MAP, CLOSE).bounds;
  const drawn = ui.component(WORLD_MAP, WORLD_MAP).children.find((child) => child.children.length > 0 && contains(child.bounds, close));
  assert.ok(drawn !== undefined, 'the world map draws a box that holds its close button');
  return drawn.bounds;
}

const frameBox = (ui, name) => ui.component(PHONE, `${PHONE}_${name}`).bounds;

const plain = (text) => text.replace(/<[^>]*>/g, '');

const shownLines = (ui) => ui.texts(CHATBOX).map(plain);

async function frameWithTheChat(frame, builtins, tab) {
  const ui = await loadTs2Build(PHONE_DIST, { width: THE_USERS_IPHONE.width, height: THE_USERS_IPHONE.height, builtins });
  ui.state('rift.engine:has_display_name', true);
  ui.open(frame);
  ui.cycles(5);
  ui.open(frame, `${frame}_chat_container`, CHATBOX);
  ui.cycles(10);
  ui.chat(0, '', GAME_LINE);
  ui.chat(2, 'Ann', PUBLIC_LINE);
  ui.cycles(5);

  const button = ui.component(CHATBOX, `chatbox_tab${tab.button}`);
  const switchAt = button.options.findIndex((option) => plain(option) === SWITCH_TAB);
  assert.ok(switchAt >= 0, `the ${tab.name} tab offers "${SWITCH_TAB}"`);
  button.option(switchAt + 1);
  ui.cycles(5);

  assertTheChatShows(ui, tab, `on ${frame}, before the map opens`);
  return ui;
}

const phoneWithTheChat = (tab) => frameWithTheChat(PHONE, phoneClient(THE_USERS_IPHONE), tab);

const desktopWithTheChat = (tab) => frameWithTheChat(DESKTOP, { worldmap_loaded_is: () => true }, tab);

function closeTheMap(ui, frame) {
  assert.ok(runtime.closeSub(frameSlotId(frame, 'floater')), 'the floater held the world map');
  ui.cycles(5);
  assert.throws(() => ui.component(WORLD_MAP, CLOSE), /has not made|not loaded/, 'the world map is no longer open');
}

function frameSlotId(frame, slot) {
  const definition = JSON.parse(readFileSync(join(PHONE_DIST, 'interfaces.json'), 'utf8')).find((each) => each.name === frame);
  const named = definition.componentRefs.find((each) => each.name === `${frame}_${slot}`);
  return (definition.id << 16) | named.component;
}

function assertTheChatShows(ui, tab, what) {
  const lines = shownLines(ui);
  assert.equal(ui.call(CHATBOX_OPEN), 0, `${what}: the chat view is a tab, not the hidden view`);
  assert.equal(ui.component(CHATBOX, CHAT_LINES).hidden, false, `${what}: the chat's lines and input are shown`);
  assert.equal(ui.component(CHATBOX, CHAT_TABS).hidden, false, `${what}: the chat's tabs are shown`);
  assert.ok(lines.includes(tab.shows), `${what}: ${tab.name} is selected, so "${tab.shows}" shows (it shows ${JSON.stringify(lines)})`);
  assert.ok(!lines.includes(tab.hides), `${what}: ${tab.name} is selected, so "${tab.hides}" does not show`);
}

function assertFillsTheFloaterBelowTheChatTabRow(map, floater, what) {
  assert.equal(map.x, floater.x, `${what}: the map starts at the floater's left edge (no second safe-area gap)`);
  assert.equal(map.y, floater.y + UNDER_THE_CHAT_TAB_ROW, `${what}: its top sits under the chat's tab row`);
  assert.equal(bottom(map), bottom(floater), `${what}: its bottom is the floater's, so nothing is cut off`);
}

before(() => buildThePhoneFrameWithTheWorldMap());

for (const phone of PHONES) {
  test(`on a phone (${phone.name}) the floating world map fills its slot below the chat's tab row and stops at the expanded tab column`, async () => {
    const ui = await phoneFrame(phone);
    openTheWorldMapFloating(ui, PHONE);
    const map = theMap(ui);
    const tabs = frameBox(ui, 'side_right_tabs');

    assertFillsTheFloaterBelowTheChatTabRow(map, frameBox(ui, 'floater'), 'tabs expanded');
    assert.equal(right(map), tabs.x, `its right edge ${right(map)} is the tab column's left edge ${tabs.x}`);
  });

  test(`on a phone (${phone.name}) with the tabs collapsed the floating world map reaches further, to the collapsed column`, async () => {
    const ui = await phoneFrame(phone);
    openTheWorldMapFloating(ui, PHONE);
    const expandedRight = right(theMap(ui));

    press(ui, COLLAPSE);
    const map = theMap(ui);
    const tabs = frameBox(ui, 'side_right_tabs');

    assertFillsTheFloaterBelowTheChatTabRow(map, frameBox(ui, 'floater'), 'tabs collapsed');
    assert.equal(right(map), tabs.x, `its right edge ${right(map)} is the collapsed column's left edge ${tabs.x}`);
    assert.ok(right(map) > expandedRight, `it reaches further than with the tabs expanded (${right(map)} past ${expandedRight})`);
  });

  test(`on a phone (${phone.name}) with a side panel open the floating world map stops at the panel`, async () => {
    const ui = await phoneFrame(phone);
    openTheWorldMapFloating(ui, PHONE);

    press(ui, OPEN_A_PANEL);
    const panel = ui.component(PHONE, `${PHONE}_side_container`);
    const map = theMap(ui);

    assert.equal(panel.hidden, false, 'the side panel is open');
    assertFillsTheFloaterBelowTheChatTabRow(map, frameBox(ui, 'floater'), 'a side panel open');
    assert.equal(right(map), panel.bounds.x, `its right edge ${right(map)} is the side panel's left edge ${panel.bounds.x}`);

    press(ui, COLLAPSE);
    const collapsedPanel = ui.component(PHONE, `${PHONE}_side_container`).bounds;
    assert.equal(right(theMap(ui)), collapsedPanel.x, 'with the tabs collapsed it still stops at the panel');
  });

  test(`on a phone (${phone.name}) the fullscreen world map still keeps to the safe area`, async () => {
    const ui = await loadTs2Build(PHONE_DIST, { width: phone.width, height: phone.height, builtins: phoneClient(phone) });
    ui.open(WORLD_MAP);
    ui.cycles(5);
    const map = theMap(ui);

    assert.equal(map.x, phone.left, 'from the safe area\'s left');
    assert.equal(right(map), phone.width - phone.right, 'to the safe area\'s right');
    assert.equal(bottom(map), phone.height - phone.bottom, 'to the safe area\'s bottom, above the home bar');
    assert.ok(map.y >= phone.top, 'below the safe area\'s top');
  });
}

test('on the desktop frame the floating world map still fills its slot', async () => {
  const ui = await loadTs2Build(PHONE_DIST, { width: THE_USERS_IPHONE.width, height: THE_USERS_IPHONE.height, builtins: { worldmap_loaded_is: () => true } });
  ui.open(DESKTOP);
  ui.cycles(5);
  openTheWorldMapFloating(ui, DESKTOP);

  assert.deepEqual(theMap(ui), ui.component(DESKTOP, `${DESKTOP}_floater`).bounds);
});

for (const tab of CHAT_TABS_TO_SELECT) {
  test(`on a phone the chat hides while the floating world map is open, and comes back on ${tab.name} when the map closes`, async () => {
    const ui = await phoneWithTheChat(tab);

    openTheWorldMapFloating(ui, PHONE);
    const tabRow = ui.component(CHATBOX, CHAT_TABS);
    assert.equal(tabRow.hidden, false, 'with the map open the chat\'s tab row stays');
    assert.ok(theMap(ui).y >= bottom(tabRow.bounds), `with the map open its top ${theMap(ui).y} sits below the tab row (to ${bottom(tabRow.bounds)})`);
    assert.deepEqual(theMap(ui), THE_MAP_BELOW_THE_CHAT_TAB_ROW, 'with the map open it dodges the chat\'s tab row');
    const lines = shownLines(ui);
    assert.notEqual(ui.call(CHATBOX_OPEN), 0, 'with the map open the chat view is the hidden view');
    assert.equal(ui.component(CHATBOX, CHAT_LINES).hidden, true, 'with the map open the chat\'s lines and input are hidden');
    assert.ok(!lines.includes(GAME_LINE) && !lines.includes(PUBLIC_LINE), `with the map open no chat line shows (it shows ${JSON.stringify(lines)})`);

    closeTheMap(ui, PHONE);
    assertTheChatShows(ui, tab, 'after the map closes');
  });
}

test('on a phone a chat the player hid with Toggle Chatbox stays hidden while the floating world map opens and closes', async () => {
  const ui = await phoneWithTheChat(PUBLIC_TAB);

  press(ui, TOGGLE_CHATBOX);
  const assertStillHidden = (what) => {
    assert.equal(ui.component(CHATBOX, CHAT_LINES).hidden, true, `${what}: the chat's lines and input are hidden`);
    assert.equal(ui.component(CHATBOX, CHAT_TABS).hidden, true, `${what}: the chat's tabs are hidden`);
    assert.deepEqual(shownLines(ui), [], `${what}: the chat shows nothing`);
  };
  assertStillHidden('the player hid the chat');

  openTheWorldMapFloating(ui, PHONE);
  assertStillHidden('with the map open');

  closeTheMap(ui, PHONE);
  assertStillHidden('after the map closes');
});

test('on the desktop frame opening and closing the floating world map changes nothing about the chat', async () => {
  const ui = await desktopWithTheChat(PUBLIC_TAB);
  const before = shownLines(ui);

  openTheWorldMapFloating(ui, DESKTOP);
  assertTheChatShows(ui, PUBLIC_TAB, 'with the map open');
  assert.deepEqual(shownLines(ui), before, 'with the map open the chat shows what it showed');

  closeTheMap(ui, DESKTOP);
  assertTheChatShows(ui, PUBLIC_TAB, 'after the map closes');
  assert.deepEqual(shownLines(ui), before, 'after the map closes the chat shows what it showed');
});
