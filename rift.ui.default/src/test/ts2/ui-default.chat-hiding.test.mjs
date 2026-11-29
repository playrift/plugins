import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import { parse } from 'smol-toml';
import { Runtime } from '@playrift/ts2-web-runtime';
import { loadTs2Build } from '@playrift/ts2-test-kit';

const BUILD = 'build/ts2-api';
const MOBILE_TOPLEVEL = 'src/main/resources/META-INF/rift/toplevels/mobile.toml';

const PHONE = 'toplevel_mobile';
const DESKTOP = 'toplevel_resizable';
const CHATBOX = 'chatbox';
const CHAT_LINES = 'chatbox_chatarea';
const CHAT_TABS = 'chatbox_controls';
const MODAL = 'equipment';
const FLOATING_PANEL = 'ignore';
const SIDE_PANEL_TABS = [9, 10];
const OPEN_A_SIDE_PANEL = 'Logout';
const TOGGLE_CHATBOX = 'Toggle Chatbox';
const SWITCH_TAB = 'Switch tab';
const CHATBOX_OPEN = 'lib.lib.overlay.chatboxOpen';
const SIGNAL_HIGH_PRIORITY_INTERFACE = 'lib.lib.high-priority-interface.signalHighPriorityInterface';
const HIDECHAT_ENTRYPOINT = 'toplevel_mobile.toplevel-mobile.chat.mobileHidechatEntrypoint';
const CHAT_SHOWN = 0;
const GAME_LINE = 'a game message';
const PUBLIC_LINE = 'hello public';
const GAME_TAB = { name: 'Game', button: 1, shows: GAME_LINE, hides: PUBLIC_LINE };
const MODAL_SLOT_W = 512;
const SIDE_PANEL_W = 204;
const SIDE_PANEL_PAD = 3;

const THE_USERS_IPHONE = { width: 1044, height: 482, left: 74, right: 74 };
const A_NARROW_PHONE = { width: 800, height: 400, left: 0, right: 0 };

let runtime;
const openSub = Runtime.prototype.openSub;
Runtime.prototype.openSub = function openSubKeepingTheRuntime(...args) {
  runtime = this;
  return openSub.apply(this, args);
};

const plain = (text) => text.replace(/<[^>]*>/g, '');

const shownLines = (ui) => ui.texts(CHATBOX).map(plain);

function slotOf(frame, slot) {
  return idOf(frame, `${frame}_${slot}`);
}

function idOf(iface, ref) {
  const definition = JSON.parse(readFileSync(join(BUILD, 'interfaces.json'), 'utf8')).find((each) => each.name === iface);
  const named = definition.componentRefs.find((each) => each.name === ref);
  assert.ok(named !== undefined && named.childIndex < 0, `${iface} names a component ${ref}`);
  return (definition.id << 16) | named.component;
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
    safearea_miny_get: () => 0,
    safearea_maxx_get: () => phone.width - phone.right,
    safearea_maxy_get: () => phone.height,
  };
}

async function frameWithTheChat(frame, phone, builtins) {
  const ui = await loadTs2Build(BUILD, { width: phone.width, height: phone.height, builtins });
  ui.state('rift.engine:has_display_name', true);
  ui.open(frame);
  ui.cycles(5);
  for (const side of SIDE_PANEL_TABS) ui.open(frame, `${frame}_side${side}`, 'logout');
  ui.open(frame, `${frame}_chat_container`, CHATBOX);
  ui.cycles(10);
  ui.chat(0, '', GAME_LINE);
  ui.chat(2, 'Ann', PUBLIC_LINE);
  ui.cycles(5);

  switchTo(ui, GAME_TAB);
  assertTheChatShows(ui, GAME_TAB, `on ${frame}, before anything opens`);
  return ui;
}

const phoneWithTheChat = (phone = THE_USERS_IPHONE) => frameWithTheChat(PHONE, phone, phoneClient(phone));

const desktopWithTheChat = () => frameWithTheChat(DESKTOP, THE_USERS_IPHONE, {});

function switchTo(ui, tab) {
  const button = ui.component(CHATBOX, `chatbox_tab${tab.button}`);
  const switchAt = button.options.findIndex((option) => plain(option) === SWITCH_TAB);
  assert.ok(switchAt >= 0, `the ${tab.name} tab offers "${SWITCH_TAB}"`);
  button.option(switchAt + 1);
  ui.cycles(5);
}

function press(ui, option) {
  ui.find(PHONE, { option }).option(1);
  ui.cycles(5);
}

function openTheModal(ui, frame) {
  ui.open(frame, `${frame}_mainmodal`, MODAL);
  ui.cycles(5);
}

function openTheFloatingPanelSignallingHighPriority(ui, frame) {
  ui.open(frame, `${frame}_floater`, FLOATING_PANEL);
  ui.cycles(5);
  ui.call(SIGNAL_HIGH_PRIORITY_INTERFACE, idOf(FLOATING_PANEL, FLOATING_PANEL));
  ui.cycles(5);
}

function close(ui, frame, slot) {
  assert.ok(runtime.closeSub(slotOf(frame, slot)), `${frame}'s ${slot} held something to close`);
  ui.cycles(5);
}

function assertTheChatShows(ui, tab, what) {
  const lines = shownLines(ui);
  assert.equal(ui.call(CHATBOX_OPEN), CHAT_SHOWN, `${what}: the chat view is a tab, not the hidden view`);
  assert.equal(ui.component(CHATBOX, CHAT_LINES).hidden, false, `${what}: the chat's lines and input are shown`);
  assert.equal(ui.component(CHATBOX, CHAT_TABS).hidden, false, `${what}: the chat's tab row is shown`);
  assert.ok(lines.includes(tab.shows), `${what}: ${tab.name} is selected, so "${tab.shows}" shows (it shows ${JSON.stringify(lines)})`);
  assert.ok(!lines.includes(tab.hides), `${what}: ${tab.name} is selected, so "${tab.hides}" does not show`);
}

function assertTheChatIsHiddenBelowItsTabRow(ui, what) {
  const lines = shownLines(ui);
  assert.notEqual(ui.call(CHATBOX_OPEN), CHAT_SHOWN, `${what}: the chat view is the hidden view`);
  assert.equal(ui.component(CHATBOX, CHAT_LINES).hidden, true, `${what}: the chat's lines and input are hidden`);
  assert.equal(ui.component(CHATBOX, CHAT_TABS).hidden, false, `${what}: the chat's tab row stays`);
  assert.ok(!lines.includes(GAME_LINE) && !lines.includes(PUBLIC_LINE), `${what}: no chat line shows (it shows ${JSON.stringify(lines)})`);
}

function assertTheSidePanel(ui, shown, what) {
  assert.equal(ui.component(PHONE, `${PHONE}_side_container`).hidden, !shown, `${what}: the side panel is ${shown ? 'open' : 'closed'}`);
}

function frontWidth(ui) {
  return ui.component(PHONE, `${PHONE}_hud_container_front`).bounds.width;
}

test('on a phone with the chat on Game, a panel opened into the main modal hides the chat below its tab row, and closing it brings Game back', async () => {
  const ui = await phoneWithTheChat();

  openTheModal(ui, PHONE);
  assertTheChatIsHiddenBelowItsTabRow(ui, 'with the modal open');

  close(ui, PHONE, 'mainmodal');
  assertTheChatShows(ui, GAME_TAB, 'after the modal closes');
});

test('on a phone a chat the player collapsed stays collapsed through a main modal opening and closing', async () => {
  const ui = await phoneWithTheChat();

  switchTo(ui, GAME_TAB);
  assert.equal(ui.component(CHATBOX, CHAT_LINES).hidden, true, 'a second tap on Game collapses the chat');

  openTheModal(ui, PHONE);
  assert.equal(ui.component(CHATBOX, CHAT_LINES).hidden, true, 'with the modal open the chat stays collapsed');

  close(ui, PHONE, 'mainmodal');
  assert.equal(ui.component(CHATBOX, CHAT_LINES).hidden, true, 'after the modal closes the chat stays collapsed');
  assert.equal(ui.component(CHATBOX, CHAT_TABS).hidden, false, 'after the modal closes its tab row shows');
  assert.deepEqual(shownLines(ui).filter((line) => line === GAME_LINE || line === PUBLIC_LINE), [], 'after the modal closes no chat line shows');
});

test('on a phone a chat the player hid with Toggle Chatbox stays hidden through a main modal opening and closing', async () => {
  const ui = await phoneWithTheChat();

  press(ui, TOGGLE_CHATBOX);
  const assertStillHidden = (what) => {
    assert.equal(ui.component(CHATBOX, CHAT_LINES).hidden, true, `${what}: the chat's lines and input are hidden`);
    assert.equal(ui.component(CHATBOX, CHAT_TABS).hidden, true, `${what}: the chat's tab row is hidden`);
    assert.deepEqual(shownLines(ui), [], `${what}: the chat shows nothing`);
  };
  assertStillHidden('the player hid the chat');

  openTheModal(ui, PHONE);
  assertStillHidden('with the modal open');

  close(ui, PHONE, 'mainmodal');
  assertStillHidden('after the modal closes');

  press(ui, TOGGLE_CHATBOX);
  assertTheChatShows(ui, GAME_TAB, 'after the player shows the chat again');
});

test('on a phone an interface in the floater that calls signalHighPriorityInterface hides the chat until the floater empties', async () => {
  const ui = await phoneWithTheChat();

  openTheFloatingPanelSignallingHighPriority(ui, PHONE);
  assertTheChatIsHiddenBelowItsTabRow(ui, 'with the floating panel open');

  close(ui, PHONE, 'floater');
  assertTheChatShows(ui, GAME_TAB, 'after the floater empties');
});

for (const [first, second] of [['floater', 'mainmodal'], ['mainmodal', 'floater']]) {
  test(`on a phone with the main modal and the floater both hiding the chat, it comes back only once both are empty (the ${first} first)`, async () => {
    const ui = await phoneWithTheChat();

    openTheFloatingPanelSignallingHighPriority(ui, PHONE);
    openTheModal(ui, PHONE);
    assertTheChatIsHiddenBelowItsTabRow(ui, 'with both open');

    close(ui, PHONE, first);
    assertTheChatIsHiddenBelowItsTabRow(ui, `with the ${first} empty and the ${second} still open`);

    close(ui, PHONE, second);
    assertTheChatShows(ui, GAME_TAB, 'after both empty');
  });
}

test('on the desktop frame a main modal and an interface calling signalHighPriorityInterface change nothing about the chat', async () => {
  const ui = await desktopWithTheChat();
  const before = shownLines(ui);

  openTheModal(ui, DESKTOP);
  openTheFloatingPanelSignallingHighPriority(ui, DESKTOP);
  assertTheChatShows(ui, GAME_TAB, 'with both open');
  assert.deepEqual(shownLines(ui), before, 'with both open the chat shows what it showed');

  close(ui, DESKTOP, 'mainmodal');
  close(ui, DESKTOP, 'floater');
  assertTheChatShows(ui, GAME_TAB, 'after both close');
  assert.deepEqual(shownLines(ui), before, 'after both close the chat shows what it showed');
});

for (const [how, hide] of [
  ['a main modal', (ui) => openTheModal(ui, PHONE)],
  ['the server\'s hide-chat entrypoint', (ui) => ui.call(HIDECHAT_ENTRYPOINT, -1, -1)],
]) {
  test(`switching from the phone frame to the desktop frame while ${how} hides the chat brings the chat back`, async () => {
    const ui = await phoneWithTheChat();
    hide(ui);
    ui.cycles(5);
    assertTheChatIsHiddenBelowItsTabRow(ui, `with ${how} hiding it on the phone`);

    for (const leaving of parse(readFileSync(MOBILE_TOPLEVEL, 'utf8')).on_hide ?? []) ui.call(leaving.script, ...(leaving.arguments ?? []));
    ui.open(DESKTOP);
    ui.cycles(5);
    ui.open(DESKTOP, `${DESKTOP}_chat_container`, CHATBOX);
    ui.cycles(10);

    assertTheChatShows(ui, GAME_TAB, 'on the desktop frame');
  });
}

test('on a phone too narrow for the main modal beside the side panel, a main modal opening closes the side panel', async () => {
  const ui = await phoneWithTheChat(A_NARROW_PHONE);
  assert.ok(frontWidth(ui) <= MODAL_SLOT_W + SIDE_PANEL_W - SIDE_PANEL_PAD, `the phone is narrow (${frontWidth(ui)})`);
  press(ui, OPEN_A_SIDE_PANEL);
  assertTheSidePanel(ui, true, 'before the modal opens');

  openTheModal(ui, PHONE);
  assertTheSidePanel(ui, false, 'with the modal open');
});

test('on a phone wide enough for the main modal beside the side panel, a main modal opening leaves the side panel open', async () => {
  const ui = await phoneWithTheChat();
  assert.ok(frontWidth(ui) > MODAL_SLOT_W + SIDE_PANEL_W - SIDE_PANEL_PAD, `the phone is wide (${frontWidth(ui)})`);
  press(ui, OPEN_A_SIDE_PANEL);
  assertTheSidePanel(ui, true, 'before the modal opens');

  openTheModal(ui, PHONE);
  assertTheSidePanel(ui, true, 'with the modal open');

  close(ui, PHONE, 'mainmodal');
  assertTheSidePanel(ui, true, 'after the modal closes');
});

test('on a wide phone with the player\'s chat off, a main modal opening closes the side panel only when the server sets the modal check', async () => {
  for (const [modalCheck, closes] of [[0, false], [1, true]]) {
    const ui = await phoneWithTheChat();
    ui.state('game:osm_modal_check', modalCheck);
    press(ui, TOGGLE_CHATBOX);
    press(ui, OPEN_A_SIDE_PANEL);
    assertTheSidePanel(ui, true, `modal check ${modalCheck}, before the modal opens`);

    openTheModal(ui, PHONE);
    assertTheSidePanel(ui, !closes, `modal check ${modalCheck}, with the modal open`);
  }
});
