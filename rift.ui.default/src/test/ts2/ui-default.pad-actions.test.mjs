import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import { loadTs2Build } from '@playrift/ts2-test-kit';

const BUILD = 'build/ts2-api';

const FRAMES = ['toplevel_resizable', 'toplevel_classic', 'toplevel_mobile'];
const ESCAPE_PRESS = ['ui_cancel', 'ui_close_dialog'];
const MESLAYER_MESSAGE_BOX = 'chatbox.meslayer.meslayerMode1';
const MESLAYER_NAME_SEARCH = 'chatbox.meslayer.meslayerMode18';
const MESLAYER = 'chatbox_meslayer';
const MESLAYER_OPEN = 'chatbox.meslayer.meslayerOpen';
const MESLAYER_CLOSE = 'chatbox.meslayer.meslayerClose';
const REFUSING_MESLAYER_MODES = [14, 17, 18, 11];

const CHATBOX = 'chatbox';
const CHAT_MODAL = 'chatbox_chatmodal';
const INVENTORY = 'inventory';
const MODAL_PANEL = 'equipment';
const FLOATING_PANEL = 'ignore';
const SIDE_PANEL = 'logout';
const CLOSE_REQUEST = 'if_close';

const SKILLS = { side: 1, option: 'Skills' };
const INVENTORY_TAB = { side: 3, option: 'Inventory' };
const LOGOUT = { side: 10, option: 'Logout' };
const SETTINGS = { side: 11, option: 'Settings' };
const ACCOUNT = { side: 8, option: 'Account' };
const SIDES = 14;
const FLASHSIDE = 'game:flashside';
const HOTKEY_CANNOT_CLOSE_SIDEPANEL = 'game:hotkey_cannot_close_sidepanel';
const FRAMES_WITHOUT_A_TAB = ['toplevel_classic', 'toplevel_mobile'];

const TAB_ACTIONS = [
  { action: 'tab_combat', side: 0 },
  { action: 'tab_skills', side: 1 },
  { action: 'tab_quests', side: 2 },
  { action: 'tab_worn', side: 4 },
  { action: 'tab_prayer', side: 5 },
  { action: 'tab_magic', side: 6 },
  { action: 'tab_clan', side: 7 },
  { action: 'tab_account', side: 8 },
  { action: 'tab_friends', side: 9 },
  { action: 'tab_logout', side: 10 },
  { action: 'tab_settings', side: 11 },
  { action: 'tab_emotes', side: 12 },
  { action: 'tab_music', side: 13 },
];

const STONES = {
  toplevel_resizable: {
    Skills: { row: 'toplevel_resizable_side_top_stones', child: 1 },
    Inventory: { row: 'toplevel_resizable_side_top_stones', child: 3 },
    Logout: { row: 'toplevel_resizable_side_bottom_stones', child: 3 },
    Settings: { row: 'toplevel_resizable_side_bottom_stones', child: 4 },
  },
  toplevel_classic: {
    Skills: { row: 'toplevel_classic_side_movable_stones', child: 1 },
    Inventory: { row: 'toplevel_classic_side_movable_stones', child: 3 },
    Logout: { stone: 'toplevel_classic_stone10' },
    Settings: { row: 'toplevel_classic_side_static_stones', child: 3 },
  },
  toplevel_mobile: {
    Skills: { row: 'toplevel_mobile_tabs_right_stones', child: 0 },
    Inventory: { row: 'toplevel_mobile_tabs_left_stones', child: 0 },
    Logout: { row: 'toplevel_mobile_logout_stones', child: 0 },
    Settings: { row: 'toplevel_mobile_tabs_right_stones', child: 5 },
  },
};

const KEYBOARD_TIMEOUT_AHEAD = -2;

function componentOf(frame, ref) {
  const definition = JSON.parse(readFileSync(join(BUILD, 'interfaces.json'), 'utf8')).find((each) => each.name === frame);
  const named = definition.componentRefs.find((each) => each.name === ref);
  assert.ok(named !== undefined && named.childIndex < 0, `${frame} names a component ${ref}`);
  return named.component;
}

function stoneOf(frame, tab) {
  const stone = STONES[frame][tab.option];
  if (stone.stone !== undefined) return stone.stone;
  return `${frame}:${componentOf(frame, stone.row)}/${stone.child}`;
}

async function frameWithPanels(frame, { builtins = {}, inventory = true } = {}) {
  const ui = await loadTs2Build(BUILD, { builtins });
  ui.state('rift.engine:has_display_name', true);
  ui.open(frame);
  ui.cycles(5);
  ui.open(frame, `${frame}_chat_container`, CHATBOX);
  if (inventory) ui.open(frame, `${frame}_side${INVENTORY_TAB.side}`, INVENTORY);
  ui.open(frame, `${frame}_side${SKILLS.side}`, SIDE_PANEL);
  ui.open(frame, `${frame}_side${LOGOUT.side}`, SIDE_PANEL);
  ui.cycles(5);
  return ui;
}

function selectTab(ui, frame, tab) {
  ui.find(frame, { option: tab.option }).option(1);
  ui.cycles(2);
  assertShowing(ui, frame, tab, `after ${tab.option} is clicked`);
}

function press(ui, action) {
  ui.pressAction(action);
  ui.cycles(2);
}

function openInto(ui, iface, slot, panel) {
  ui.open(iface, slot, panel);
  ui.cycles(5);
}

function openTheMainModal(ui, frame) {
  openInto(ui, frame, `${frame}_mainmodal`, MODAL_PANEL);
}

function closeRequests(ui) {
  return ui.calls(CLOSE_REQUEST).length;
}

function closeSendsClose(ui, frame, what) {
  const before = closeRequests(ui);
  press(ui, 'ui_close_dialog');
  assert.equal(closeRequests(ui), before + 1, `${frame}, ${what}: ui_close_dialog asks the server to close the modal`);
}

function closeIsRefused(ui, frame, what) {
  const before = closeRequests(ui);
  press(ui, 'ui_close_dialog');
  assert.equal(closeRequests(ui), before, `${frame}, ${what}: ui_close_dialog closes nothing`);
}

function meslayerShows(ui) {
  ui.cycles(1);
  return !ui.component(CHATBOX, MESLAYER).hidden;
}

function assertShowing(ui, frame, tab, what) {
  for (let side = 0; side < SIDES; side++) {
    const hidden = ui.component(frame, `${frame}_side${side}`).hidden;
    assert.equal(hidden, side !== tab.side, `${frame}, ${what}: side${side} is ${side === tab.side ? 'shown' : 'put away'}`);
  }
}

function assertSideClosed(ui, frame, what) {
  ui.cycles(1);
  assert.equal(ui.component(frame, `${frame}_side_container`).hidden, true, `${frame}, ${what}: the side panel is closed`);
}

async function frameWithEveryPanel(frame) {
  const ui = await frameWithPanels(frame);
  for (const tab of TAB_ACTIONS) ui.open(frame, `${frame}_side${tab.side}`, SIDE_PANEL);
  ui.cycles(5);
  return ui;
}

test('ui_close_dialog asks the server to close what the main modal, the side modal or the chat modal holds', async () => {
  for (const frame of FRAMES) {
    const main = await frameWithPanels(frame);
    openTheMainModal(main, frame);
    closeSendsClose(main, frame, 'with the main modal open');

    const side = await frameWithPanels(frame);
    openInto(side, frame, `${frame}_sidemodal`, MODAL_PANEL);
    closeSendsClose(side, frame, 'with the side modal open');

    const chat = await frameWithPanels(frame);
    openInto(chat, CHATBOX, CHAT_MODAL, MODAL_PANEL);
    closeSendsClose(chat, frame, 'with the chat modal open');
  }
});

test('ui_close_dialog closes nothing while no modal holds anything', async () => {
  for (const frame of FRAMES) {
    const ui = await frameWithPanels(frame);
    closeIsRefused(ui, frame, 'with no modal open');
  }
});

test('ui_cancel closes no window: the main, the side and the chat modal stay open', async () => {
  for (const frame of FRAMES) {
    const ui = await frameWithPanels(frame);
    openTheMainModal(ui, frame);
    openInto(ui, frame, `${frame}_sidemodal`, MODAL_PANEL);
    openInto(ui, CHATBOX, CHAT_MODAL, MODAL_PANEL);
    const before = closeRequests(ui);

    press(ui, 'ui_cancel');

    assert.equal(closeRequests(ui), before, `${frame}: ui_cancel asks the server to close nothing`);
  }
});

test('ui_close_dialog is refused while a chat dialogue holds the keyboard (dialogueMayAdvance), and closes once it lets go', async () => {
  for (const frame of FRAMES) {
    const clock = { now: 0 };
    const ui = await frameWithPanels(frame, { builtins: { clientclock: () => clock.now } });
    openTheMainModal(ui, frame);

    clock.now = KEYBOARD_TIMEOUT_AHEAD;
    closeIsRefused(ui, frame, 'while the keyboard timeout is ahead of the clock');

    clock.now = 0;
    closeSendsClose(ui, frame, 'once the keyboard timeout is behind the clock');
  }
});

test('ui_close_dialog is refused while the chat layer is in each mode Esc leaves alone, and closes once the layer closes', async () => {
  for (const frame of FRAMES) {
    for (const mode of REFUSING_MESLAYER_MODES) {
      const ui = await frameWithPanels(frame);
      openTheMainModal(ui, frame);

      ui.call(MESLAYER_OPEN, mode);
      ui.cycles(1);
      closeIsRefused(ui, frame, `with the chat layer in mode ${mode}`);

      ui.call(MESLAYER_CLOSE, 1, 0, 0);
      ui.cycles(1);
      closeSendsClose(ui, frame, `after the chat layer in mode ${mode} closes`);
    }
  }
});

test('ui_close_dialog is refused while the floater holds something, and closes once it empties', async () => {
  for (const frame of FRAMES) {
    const ui = await frameWithPanels(frame);
    openTheMainModal(ui, frame);
    openInto(ui, frame, `${frame}_floater`, FLOATING_PANEL);
    closeIsRefused(ui, frame, 'with the floater open');

    assert.ok(ui.close(frame, `${frame}_floater`), `${frame}'s floater held something to close`);
    ui.cycles(1);
    closeSendsClose(ui, frame, 'after the floater empties');
  }
});

test('ui_cancel stops a typing prompt in the chatbox and closes no window; the next ui_close_dialog closes the window', async () => {
  for (const frame of FRAMES) {
    const ui = await frameWithPanels(frame);
    openTheMainModal(ui, frame);
    ui.call(MESLAYER_NAME_SEARCH);
    assert.equal(meslayerShows(ui), true, `${frame}: the prompt is open`);
    const before = closeRequests(ui);

    press(ui, 'ui_cancel');
    assert.equal(meslayerShows(ui), false, `${frame}: ui_cancel closes the prompt`);
    assert.equal(closeRequests(ui), before, `${frame}: ui_cancel closes no window`);

    closeSendsClose(ui, frame, 'after the prompt is stopped');
  }
});

test('one Esc press (ui_cancel and ui_close_dialog together) stops a chatbox prompt and closes no window: the prompt handles the press; the next press closes the window', async () => {
  for (const frame of FRAMES) {
    const ui = await frameWithPanels(frame);
    openTheMainModal(ui, frame);
    ui.call(MESLAYER_NAME_SEARCH);
    assert.equal(meslayerShows(ui), true, `${frame}: the prompt is open`);
    const before = closeRequests(ui);

    press(ui, ESCAPE_PRESS);
    assert.equal(meslayerShows(ui), false, `${frame}: the prompt is stopped`);
    assert.equal(closeRequests(ui), before, `${frame}: no window closes`);
    assert.equal(ui.actionHandled('ui_cancel'), true, `${frame}: the prompt handled ui_cancel`);
    assert.equal(ui.actionHandled('ui_close_dialog'), true, `${frame}: ui_close_dialog was stopped with the press`);

    press(ui, ESCAPE_PRESS);
    assert.equal(closeRequests(ui), before + 1, `${frame}: the next press closes the window`);
    assert.equal(ui.actionHandled('ui_cancel'), false, `${frame}: with no prompt, nothing handles ui_cancel`);
  }
});

test('each frame turns the window actions\' keys on when it loads', async () => {
  for (const frame of FRAMES) {
    const ui = await loadTs2Build(BUILD);
    assert.equal(ui.windowKeys(), 0, `${frame}: the keys are off before the frame loads`);

    ui.open(frame);
    ui.cycles(5);

    assert.equal(ui.windowKeys(), 1, `${frame}: the keys are on once it loads`);
  }
});

test('ui_accept continues the message box, as Space does', async () => {
  for (const frame of FRAMES) {
    const ui = await frameWithPanels(frame);
    ui.call(MESLAYER_MESSAGE_BOX, 'A message');

    press(ui, 'ui_accept');

    assert.equal(meslayerShows(ui), false, `${frame}: the message box is closed`);
  }
});

test('each tab_* shows its own side panel, sending no option to the server and moving no pad focus', async () => {
  for (const frame of FRAMES) {
    for (const tab of TAB_ACTIONS) {
      const ui = await frameWithEveryPanel(frame);
      selectTab(ui, frame, INVENTORY_TAB);
      const told = ui.calls('if_button').length;

      press(ui, tab.action);

      assertShowing(ui, frame, tab, `after ${tab.action}`);
      assert.equal(ui.calls('if_button').length, told, `${frame}, ${tab.action}: no option reaches the server`);
      assert.equal(ui.padFocus(), null, `${frame}, ${tab.action}: no pad focus queued`);
    }
  }
});

test('a tab_* whose side panel holds nothing leaves the side panel as it is', async () => {
  for (const frame of FRAMES) {
    const ui = await frameWithPanels(frame);
    selectTab(ui, frame, LOGOUT);

    press(ui, 'tab_quests');
    press(ui, 'tab_music');

    assertShowing(ui, frame, LOGOUT, 'after tab_quests and tab_music with nothing open there');
  }
});

test('a tab_* for the tab flashside flashes leaves the side panel as it is', async () => {
  for (const frame of FRAMES) {
    const ui = await frameWithPanels(frame);
    selectTab(ui, frame, LOGOUT);
    ui.state(FLASHSIDE, SKILLS.side + 1);
    ui.cycles(1);

    press(ui, 'tab_skills');

    assertShowing(ui, frame, LOGOUT, 'after tab_skills while Skills flashes');
  }
});

test('a tab_* is refused while a chat dialogue holds the keyboard (dialogueMayAdvance)', async () => {
  for (const frame of FRAMES) {
    const clock = { now: 0 };
    const ui = await frameWithPanels(frame, { builtins: { clientclock: () => clock.now } });
    selectTab(ui, frame, LOGOUT);

    clock.now = KEYBOARD_TIMEOUT_AHEAD;
    press(ui, 'tab_skills');
    assertShowing(ui, frame, LOGOUT, 'while the keyboard timeout is ahead of the clock');

    clock.now = 0;
    press(ui, 'tab_skills');
    assertShowing(ui, frame, SKILLS, 'once the keyboard timeout is behind the clock');
  }
});

test('on the classic and phone frames a second tab_* on the open tab closes the side panel, unless the server says it may not', async () => {
  for (const frame of FRAMES_WITHOUT_A_TAB) {
    const ui = await frameWithPanels(frame);
    selectTab(ui, frame, LOGOUT);

    press(ui, 'tab_skills');
    press(ui, 'tab_skills');
    assertSideClosed(ui, frame, 'after a second tab_skills');

    const kept = await frameWithPanels(frame);
    kept.state(HOTKEY_CANNOT_CLOSE_SIDEPANEL, 1);
    selectTab(kept, frame, LOGOUT);

    press(kept, 'tab_skills');
    press(kept, 'tab_skills');
    assertShowing(kept, frame, SKILLS, 'after a second tab_skills with hotkey_cannot_close_sidepanel set');
  }
});

test('on the stretched frame a second tab_* on the open tab keeps it open', async () => {
  const frame = 'toplevel_resizable';
  const ui = await frameWithPanels(frame);
  selectTab(ui, frame, LOGOUT);

  press(ui, 'tab_skills');
  press(ui, 'tab_skills');

  assertShowing(ui, frame, SKILLS, 'after a second tab_skills');
});

test('on the phone, which draws no Account tab, tab_account shows a panel open in the Account slot, as the side tabs\' keys did', async () => {
  const frame = 'toplevel_mobile';
  const ui = await frameWithPanels(frame);
  openInto(ui, frame, `${frame}_side${ACCOUNT.side}`, SIDE_PANEL);
  selectTab(ui, frame, LOGOUT);

  press(ui, 'tab_account');

  assertShowing(ui, frame, ACCOUNT, 'after tab_account');
});

test('a tab_* that shows its panel handles the press; one whose slot holds nothing does not', async () => {
  for (const frame of FRAMES) {
    const ui = await frameWithPanels(frame);
    selectTab(ui, frame, LOGOUT);

    press(ui, 'tab_skills');
    assert.equal(ui.actionHandled('tab_skills'), true, `${frame}: tab_skills showed Skills`);

    press(ui, 'tab_quests');
    assert.equal(ui.actionHandled('tab_quests'), false, `${frame}: tab_quests had nothing to show`);
  }
});

test('ui_close_dialog handles the press when it closes a window, and not when nothing is open', async () => {
  for (const frame of FRAMES) {
    const ui = await frameWithPanels(frame);

    press(ui, 'ui_close_dialog');
    assert.equal(ui.actionHandled('ui_close_dialog'), false, `${frame}: nothing to close`);

    openTheMainModal(ui, frame);
    press(ui, 'ui_close_dialog');
    assert.equal(ui.actionHandled('ui_close_dialog'), true, `${frame}: the main modal closed`);
  }
});

test('ui_tab_next goes to the next side panel that holds something, skipping empty ones and wrapping', async () => {
  for (const frame of FRAMES) {
    const ui = await frameWithPanels(frame);
    selectTab(ui, frame, LOGOUT);

    press(ui, 'ui_tab_next');
    assertShowing(ui, frame, SKILLS, 'after ui_tab_next from Logout');

    press(ui, 'ui_tab_next');
    assertShowing(ui, frame, INVENTORY_TAB, 'after ui_tab_next from Skills');

    press(ui, 'ui_tab_next');
    assertShowing(ui, frame, LOGOUT, 'after ui_tab_next from Inventory');
  }
});

test('ui_tab_previous goes to the previous side panel that holds something, skipping empty ones and wrapping', async () => {
  for (const frame of FRAMES) {
    const ui = await frameWithPanels(frame);
    selectTab(ui, frame, SKILLS);

    press(ui, 'ui_tab_previous');
    assertShowing(ui, frame, LOGOUT, 'after ui_tab_previous from Skills');

    press(ui, 'ui_tab_previous');
    assertShowing(ui, frame, INVENTORY_TAB, 'after ui_tab_previous from Logout');

    press(ui, 'ui_tab_previous');
    assertShowing(ui, frame, SKILLS, 'after ui_tab_previous from Inventory');
  }
});

test('the side tabs move the pad focus nowhere themselves', async () => {
  for (const frame of FRAMES) {
    const ui = await frameWithPanels(frame);
    selectTab(ui, frame, LOGOUT);

    press(ui, 'ui_tab_next');
    press(ui, 'ui_tab_previous');
    assert.equal(ui.padFocus(), null, `${frame}: no pad focus queued`);
  }
});

test('game_menu puts the pad focus on the stone of the side panel showing, in the row that frame draws it in', async () => {
  for (const frame of FRAMES) {
    const ui = await frameWithPanels(frame);
    openInto(ui, frame, `${frame}_side${SETTINGS.side}`, SIDE_PANEL);

    for (const tab of [SKILLS, INVENTORY_TAB, LOGOUT, SETTINGS]) {
      selectTab(ui, frame, tab);
      press(ui, 'game_menu');
      assert.equal(ui.padFocus(), stoneOf(frame, tab), `${frame}: the ${tab.option} stone`);
      assertShowing(ui, frame, tab, `after game_menu on ${tab.option}`);
    }
  }
});

test('inventory shows the inventory and puts the pad focus on it', async () => {
  for (const frame of FRAMES) {
    const ui = await frameWithPanels(frame);
    selectTab(ui, frame, LOGOUT);

    press(ui, 'inventory');
    assertShowing(ui, frame, INVENTORY_TAB, 'after inventory');
    assert.equal(ui.padFocus(), INVENTORY, `${frame}: the inventory`);
  }
});

test('inventory with nothing in the inventory slot leaves the side panel and the pad focus as they are', async () => {
  for (const frame of FRAMES) {
    const ui = await frameWithPanels(frame, { inventory: false });
    selectTab(ui, frame, LOGOUT);

    press(ui, 'inventory');
    assertShowing(ui, frame, LOGOUT, 'after inventory with no inventory open');
    assert.equal(ui.padFocus(), null, `${frame}: no pad focus queued`);
  }
});
