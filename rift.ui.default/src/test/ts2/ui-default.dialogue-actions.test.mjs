import { test } from 'node:test';
import assert from 'node:assert/strict';
import { loadTs2Build } from '@playrift/ts2-test-kit';

const BUILD = 'build/ts2-api';

const CHATMENU = 'chatmenu';
const CHATMENU_BUILD = 'chatmenu.chatmenu.helpers.chatmenuBuild';
const TITLE = 'Pick one';
const PLEASE_WAIT = 'Please wait...';
const CONTINUE = 'Click here to continue';
const CONTINUE_PANES = [
  { pane: 'chat_right', line: 'chat_right_continue' },
  { pane: 'chat_left', line: 'chat_left_continue' },
];
const PHONE = { on_mobile: () => 1 };
const DESKTOP = {};

function continues(ui) {
  return ui.calls('if_resume_pausebutton').length + ui.calls('cc_resume_pausebutton').length;
}

function press(ui, action) {
  ui.pressAction(action);
  ui.cycles(1);
}

async function chatmenuWith(options) {
  const ui = await loadTs2Build(BUILD);
  ui.open(CHATMENU);
  ui.cycles(2);
  ui.call(CHATMENU_BUILD, TITLE, options);
  ui.cycles(2);
  return ui;
}

function rowText(ui, row) {
  return ui.component(CHATMENU, `chatmenu_option${row}`).text;
}

async function continuePane(pane, builtins) {
  const ui = await loadTs2Build(BUILD, { builtins: { if_text_get: () => CONTINUE, ...builtins } });
  ui.open(pane);
  ui.cycles(2);
  return ui;
}

test('each dialogue_option_n picks choice n of the open choice list, as key n does', async () => {
  for (let row = 1; row <= 5; row++) {
    const ui = await chatmenuWith('One|Two|Three|Four|Five');

    press(ui, `dialogue_option_${row}`);

    assert.equal(continues(ui), 1, `dialogue_option_${row} answers the server once`);
    assert.equal(ui.actionHandled(`dialogue_option_${row}`), true, `dialogue_option_${row} handles the press`);
    assert.equal(rowText(ui, row), PLEASE_WAIT, `dialogue_option_${row}: its row says to wait`);
    for (let other = 1; other <= 5; other++) {
      if (other !== row) assert.notEqual(rowText(ui, other), PLEASE_WAIT, `dialogue_option_${row}: row ${other} is as it was`);
    }
  }
});

async function chatmenuInChatbox(options) {
  const ui = await loadTs2Build(BUILD);
  ui.open('toplevel_classic');
  ui.cycles(2);
  ui.open('toplevel_classic', 'toplevel_classic_chat_container', 'chatbox');
  ui.cycles(2);
  ui.state('game:chatmodal_unclamp', 1);
  ui.cycles(2);
  ui.open('chatbox', 'chatbox_chatmodal', CHATMENU);
  ui.cycles(2);
  ui.call(CHATMENU_BUILD, TITLE, options);
  ui.cycles(2);
  return ui;
}

function inside(inner, outer) {
  return (
    inner.x >= outer.x &&
    inner.y >= outer.y &&
    inner.x + inner.width <= outer.x + outer.width &&
    inner.y + inner.height <= outer.y + outer.height
  );
}

test('in the chatbox, with the chat modal unclamped as the server sets it, each dialogue_option_n picks row n, which lies inside the modal', async (t) => {
  const resumed = [];
  for (let row = 1; row <= 5; row++) {
    await t.test(`dialogue_option_${row}`, async () => {
      const ui = await chatmenuInChatbox('One|Two|Three|Four|Five');
      const modal = ui.component('chatbox', 'chatbox_chatmodal').bounds;
      const bounds = ui.component(CHATMENU, `chatmenu_option${row}`).bounds;
      const where = `row ${row} at ${JSON.stringify(bounds)}, the chat modal at ${JSON.stringify(modal)}`;

      press(ui, `dialogue_option_${row}`);

      const sent = ui.calls('cc_resume_pausebutton');
      assert.equal(sent.length, 1, `dialogue_option_${row} answers the server once (${where})`);
      const [, component, sub] = sent[0].args.match(/^continueDialog (\d+):(\d+)$/);
      assert.equal(Number(sub), row - 1, `dialogue_option_${row} answers on row ${row}`);
      resumed.push(component);
      assert.equal(ui.actionHandled(`dialogue_option_${row}`), true, `dialogue_option_${row} handles the press`);
      assert.equal(rowText(ui, row), PLEASE_WAIT, `dialogue_option_${row}: its row says to wait`);
      assert.ok(inside(bounds, modal), `${where}: the row lies inside the modal`);
    });
  }
  assert.equal(new Set(resumed).size, 1, 'every row answers on the same chatmenu component');
});

test('a dialogue_option_n past the last choice, or on an empty choice, picks nothing', async () => {
  const short = await chatmenuWith('Yes|No');
  press(short, 'dialogue_option_3');
  press(short, 'dialogue_option_5');
  assert.equal(continues(short), 0, 'with two choices, dialogue_option_3 and _5 answer nothing');
  assert.equal(short.actionHandled('dialogue_option_5'), false, 'a choice past the last does not handle the press');

  const gap = await chatmenuWith('Yes||Maybe');
  press(gap, 'dialogue_option_2');
  assert.equal(continues(gap), 0, 'an empty second choice answers nothing');
});

test('a second dialogue_option_n straight after the first is held back, as a second key press is', async () => {
  const ui = await chatmenuWith('Yes|No');

  press(ui, 'dialogue_option_1');
  press(ui, 'dialogue_option_1');

  assert.equal(continues(ui), 1);
});

test('dialogue_option_n with no choice list open answers nothing', async () => {
  const ui = await loadTs2Build(BUILD);
  ui.open('chat_right');
  ui.cycles(2);

  for (let row = 1; row <= 5; row++) press(ui, `dialogue_option_${row}`);

  assert.equal(continues(ui), 0);
});

test('ui_accept continues the dialogue in the left and right speech panes, as Space does, on the desktop and the phone', async () => {
  for (const { pane, line } of CONTINUE_PANES) {
    for (const builtins of [DESKTOP, PHONE]) {
      const ui = await continuePane(pane, builtins);

      press(ui, 'ui_accept');

      assert.equal(continues(ui), 1, `${pane}: ui_accept answers the server once`);
      assert.equal(ui.actionHandled('ui_accept'), true, `${pane}: ui_accept handles the press`);
      assert.equal(ui.component(pane, line).text, PLEASE_WAIT, `${pane}: the continue line says to wait`);
    }
  }
});

test('a second ui_accept straight after the first is held back, as a second Space is', async () => {
  for (const { pane } of CONTINUE_PANES) {
    const ui = await continuePane(pane, DESKTOP);

    press(ui, 'ui_accept');
    press(ui, 'ui_accept');

    assert.equal(continues(ui), 1, pane);
  }
});
