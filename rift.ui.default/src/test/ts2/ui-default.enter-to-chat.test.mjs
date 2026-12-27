import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import { loadTs2Build } from '@playrift/ts2-test-kit';

const BUILD = 'build/ts2-api';

const RESIZABLE = 'toplevel_resizable';
const CLASSIC = 'toplevel_classic';
const MOBILE = 'toplevel_mobile';
const DESKTOP_FRAMES = [RESIZABLE, CLASSIC];
const ESCAPE_PRESS = ['ui_cancel', 'ui_close_dialog'];

const CHATBOX = 'chatbox';
const INPUT_LINE = 'chatbox_input_line';
const CHAT_KEY = 'chatbox.chatdefault-onkey.chatDefaultOnKey';
const INPUT_LINE_HOVER = 'chatbox.chat-input.component.textColourSwapper';
const NO_NAME_HOVER_GREY = 0x5f5f5f;
const NO_CHILD = -1;
const MESLAYER_OPEN = 'chatbox.meslayer.meslayerOpen';
const MESLAYER_CLOSE = 'chatbox.meslayer.meslayerClose';
const JOIN_PROMPT = 10;
const MODAL_PANEL = 'equipment';
const INVENTORY = 'inventory';
const INVENTORY_SIDE = 3;

const ENTER = 84;
const BACKSPACE = 85;
const NO_KEY = 0;

const TYPING = { none: 0, text: 1, amount: 2, name: 3 };
const PROMPTS = [
  { script: 'chatbox.meslayer.meslayerMode7', args: ['Enter amount:'], kind: TYPING.amount },
  { script: 'chatbox.meslayer.meslayerMode19', args: ['Enter world:'], kind: TYPING.amount },
  { script: 'chatbox.meslayer.meslayerMode8', args: ['Enter name:'], kind: TYPING.name },
  { script: 'chatbox.meslayer.meslayerMode2', args: [], kind: TYPING.name },
  { script: 'chatbox.meslayer.meslayerMode6', args: ['Bob'], kind: TYPING.text },
  { script: 'chatbox.meslayer.meslayerMode18', args: [], kind: TYPING.text },
];

const PLAYER = 'Ann';
const PROMPT = `${PLAYER}: Press Enter to chat`;
const TYPED_TAG = '<col=0000ff>';
const SEE_THROUGH_TYPED_TAG = '<col=9090ff>';

const lineShowing = (typed, tag = TYPED_TAG) => `${PLAYER}: ${tag}${typed}</col>${tag}*</col>`;

async function chatboxIn(frame, wasdMovement, builtins = {}) {
  const ui = await loadTs2Build(BUILD, { builtins: { chat_playername: () => PLAYER, ...builtins } });
  ui.realm({ wasdMovement });
  ui.state('rift.engine:has_display_name', true);
  ui.open(frame);
  ui.cycles(5);
  ui.open(frame, `${frame}_chat_container`, CHATBOX);
  ui.cycles(5);
  return ui;
}

async function chatboxWithTheMainModal(frame, wasdMovement) {
  const ui = await chatboxIn(frame, wasdMovement);
  ui.open(frame, `${frame}_side${INVENTORY_SIDE}`, INVENTORY);
  ui.open(frame, `${frame}_mainmodal`, MODAL_PANEL);
  ui.cycles(5);
  return ui;
}

function press(ui, key) {
  ui.call(CHAT_KEY, key, 0);
}

function typeInto(ui, text) {
  for (const char of text) ui.call(CHAT_KEY, NO_KEY, char.charCodeAt(0));
}

function escapePress(ui) {
  ui.pressAction(ESCAPE_PRESS);
}

function inputLine(ui) {
  ui.cycles(1);
  return ui.component(CHATBOX, INPUT_LINE).text;
}

function idOf(iface, ref) {
  const built = JSON.parse(readFileSync(join(BUILD, 'interfaces.json'), 'utf8')).find((def) => def.name === iface);
  const at = built.componentRefs.find((named) => named.name === ref);
  assert.ok(at !== undefined && at.childIndex < 0, `${iface} names a component ${ref}`);
  return (built.id << 16) | at.component;
}

const closeRequests = (ui) => ui.calls('if_close').length;

const sent = (ui) => ui.calls('chat_sendpublic');

test('with WASD movement off, the chat line is as today: letters type, Enter sends, the line tells the client nothing and an Esc press closes the window', async () => {
  const ui = await chatboxWithTheMainModal(RESIZABLE, 0);

  assert.equal(inputLine(ui), lineShowing(''));

  typeInto(ui, 'wasd');
  assert.equal(inputLine(ui), lineShowing('wasd'));

  press(ui, ENTER);
  assert.deepEqual(sent(ui), [{ builtin: 'chat_sendpublic', args: '"wasd", 0' }]);
  assert.equal(inputLine(ui), lineShowing(''));

  press(ui, BACKSPACE);
  typeInto(ui, 'x');
  assert.equal(inputLine(ui), lineShowing('x'));
  ui.cycles(2);
  assert.equal(ui.keyboardTyping(), null);
  assert.equal(ui.typingKind(), null);

  const before = closeRequests(ui);
  escapePress(ui);
  assert.equal(closeRequests(ui), before + 1);
  assert.equal(ui.keyboardTyping(), null);
  assert.equal(ui.typingKind(), null);
});

for (const frame of DESKTOP_FRAMES) {
  test(`with WASD movement on, ${frame}'s chat line starts closed, showing "Press Enter to chat", and the chatbox tells the client it is closed`, async () => {
    const ui = await chatboxIn(frame, 1);

    assert.equal(inputLine(ui), PROMPT);
    assert.equal(ui.keyboardTyping(), 0);
  });
}

test('with WASD movement on, a closed chat line types no letter and sends nothing', async () => {
  const ui = await chatboxIn(RESIZABLE, 1);

  typeInto(ui, 'wasd hi');
  press(ui, BACKSPACE);

  assert.equal(inputLine(ui), PROMPT);
  assert.deepEqual(sent(ui), []);
  assert.equal(ui.keyboardTyping(), 0);
});

test('with WASD movement on, Enter opens the line as today, it types, and Enter sends it and closes it', async () => {
  const ui = await chatboxIn(RESIZABLE, 1);

  press(ui, ENTER);
  assert.equal(inputLine(ui), lineShowing(''));
  assert.equal(ui.keyboardTyping(), 1);
  assert.deepEqual(sent(ui), []);

  typeInto(ui, 'wasd');
  assert.equal(inputLine(ui), lineShowing('wasd'));

  press(ui, ENTER);
  assert.deepEqual(sent(ui), [{ builtin: 'chat_sendpublic', args: '"wasd", 0' }]);
  assert.equal(inputLine(ui), PROMPT);
  assert.equal(ui.keyboardTyping(), 0);
});

test('with WASD movement on, Enter on an open empty line closes it and sends nothing', async () => {
  const ui = await chatboxIn(RESIZABLE, 1);

  press(ui, ENTER);
  press(ui, ENTER);

  assert.deepEqual(sent(ui), []);
  assert.equal(inputLine(ui), PROMPT);
  assert.equal(ui.keyboardTyping(), 0);
});

for (const opener of ['/', ':']) {
  test(`with WASD movement on, "${opener}" opens the closed line and types itself`, async () => {
    const ui = await chatboxIn(RESIZABLE, 1);

    typeInto(ui, `${opener}hi`);

    assert.equal(inputLine(ui), lineShowing(`${opener}hi`));
    assert.equal(ui.keyboardTyping(), 1);
  });
}

test('with WASD movement on, Backspace takes a letter off an open line, and on an empty open line closes it', async () => {
  const ui = await chatboxIn(RESIZABLE, 1);

  press(ui, ENTER);
  typeInto(ui, 'hi');
  press(ui, BACKSPACE);
  assert.equal(inputLine(ui), lineShowing('h'));

  press(ui, BACKSPACE);
  assert.equal(inputLine(ui), lineShowing(''));
  assert.equal(ui.keyboardTyping(), 1);

  press(ui, BACKSPACE);
  assert.equal(inputLine(ui), PROMPT);
  assert.equal(ui.keyboardTyping(), 0);
});

for (const frame of DESKTOP_FRAMES) {
  test(`with WASD movement on, one Esc press on ${frame}'s open line clears it and closes it, and closes no window: the line handles the press; the next press closes the window`, async () => {
    const ui = await chatboxWithTheMainModal(frame, 1);
    const before = closeRequests(ui);
    press(ui, ENTER);
    typeInto(ui, 'hi');

    escapePress(ui);

    assert.equal(closeRequests(ui), before);
    assert.equal(inputLine(ui), PROMPT);
    assert.equal(ui.keyboardTyping(), 0);
    assert.deepEqual(sent(ui), []);
    assert.equal(ui.actionHandled('ui_cancel'), true);
    assert.equal(ui.actionHandled('ui_close_dialog'), true);

    escapePress(ui);
    assert.equal(closeRequests(ui), before + 1, 'the next press, with the line closed, closes the window');
    assert.equal(ui.actionHandled('ui_cancel'), false);
  });
}

test('with WASD movement on, an Esc press with the line closed closes the window', async () => {
  const ui = await chatboxWithTheMainModal(RESIZABLE, 1);
  const before = closeRequests(ui);

  escapePress(ui);

  assert.equal(closeRequests(ui), before + 1);
  assert.equal(inputLine(ui), PROMPT);
});

test('with WASD movement on, a typing box in the chatbox tells the client it is typing while open, and the line\'s state again once it closes', async () => {
  const ui = await chatboxIn(RESIZABLE, 1);

  ui.call(MESLAYER_OPEN, JOIN_PROMPT);
  assert.equal(ui.keyboardTyping(), 1);

  ui.call(MESLAYER_CLOSE, 1, 1, 0);
  assert.equal(ui.keyboardTyping(), 0);

  press(ui, ENTER);
  ui.call(MESLAYER_OPEN, JOIN_PROMPT);
  ui.call(MESLAYER_CLOSE, 1, 1, 0);
  assert.equal(ui.keyboardTyping(), 1);
});

test('with WASD movement on, the phone frame\'s chat line is as today, and its chatbox tells the client nothing', async () => {
  const ui = await chatboxIn(MOBILE, 1, { on_mobile: () => 1 });

  assert.equal(inputLine(ui), lineShowing('', SEE_THROUGH_TYPED_TAG));

  typeInto(ui, 'wasd');
  assert.equal(inputLine(ui), lineShowing('wasd', SEE_THROUGH_TYPED_TAG));

  press(ui, ENTER);
  assert.deepEqual(sent(ui), [{ builtin: 'chat_sendpublic', args: '"wasd", 0' }]);
  assert.equal(ui.keyboardTyping(), null);
});

test('with WASD movement on, each chatbox prompt tells the client the kind of text it takes as it opens, and none as it closes over the closed line', async () => {
  for (const prompt of PROMPTS) {
    const ui = await chatboxIn(RESIZABLE, 1);

    ui.call(prompt.script, ...prompt.args);
    assert.equal(ui.typingKind(), prompt.kind, `${prompt.script} opens as kind ${prompt.kind}`);

    ui.call(MESLAYER_CLOSE, 1, 1, 0);
    assert.equal(ui.typingKind(), TYPING.none, `${prompt.script} closes as none`);
  }
});

test('with WASD movement on, the chat line tells the client it takes text while open and none once closed, and a prompt closing over the open line gives text back', async () => {
  const ui = await chatboxIn(RESIZABLE, 1);

  press(ui, ENTER);
  assert.equal(ui.typingKind(), TYPING.text);

  ui.call(PROMPTS[0].script, ...PROMPTS[0].args);
  assert.equal(ui.typingKind(), TYPING.amount);

  ui.call(MESLAYER_CLOSE, 1, 1, 0);
  assert.equal(ui.typingKind(), TYPING.text);

  press(ui, ENTER);
  assert.equal(ui.typingKind(), TYPING.none);
});

test('with WASD movement off, each chatbox prompt still tells the client its kind as it opens and none as it closes, and the line itself tells it nothing', async () => {
  for (const prompt of PROMPTS) {
    const ui = await chatboxIn(RESIZABLE, 0);
    typeInto(ui, 'hi');
    ui.cycles(2);
    assert.equal(ui.typingKind(), null, `${prompt.script}: the line has told nothing`);

    ui.call(prompt.script, ...prompt.args);
    assert.equal(ui.typingKind(), prompt.kind, `${prompt.script} opens as kind ${prompt.kind}`);

    ui.call(MESLAYER_CLOSE, 1, 1, 0);
    assert.equal(ui.typingKind(), TYPING.none, `${prompt.script} closes as none`);
  }
});

test('on the phone frame each chatbox prompt tells the client its kind as it opens and none as it closes', async () => {
  for (const prompt of PROMPTS) {
    const ui = await chatboxIn(MOBILE, 1, { on_mobile: () => 1 });

    ui.call(prompt.script, ...prompt.args);
    assert.equal(ui.typingKind(), prompt.kind, `${prompt.script} opens as kind ${prompt.kind}`);

    ui.call(MESLAYER_CLOSE, 1, 1, 0);
    assert.equal(ui.typingKind(), TYPING.none, `${prompt.script} closes as none`);
  }
});

for (const frame of DESKTOP_FRAMES) {
  test(`while WASD movement is off on ${frame}, outside a prompt, nothing is told the client`, async () => {
    const kinds = [];
    const ui = await chatboxIn(frame, 0, { keyboard_typing_kind_set: (kind) => { kinds.push(kind); } });

    assert.equal(inputLine(ui), lineShowing(''));
    typeInto(ui, 'x');
    press(ui, ENTER);
    ui.pressAction('chat_open');
    ui.cycles(5);

    assert.deepEqual(kinds, []);
  });
}

for (const frame of DESKTOP_FRAMES) {
  test(`with WASD movement on, the pad's ui_cancel on ${frame}'s open line clears it and closes it as Esc does, closing no window, and the next ui_close_dialog closes the window`, async () => {
    const ui = await chatboxWithTheMainModal(frame, 1);
    const before = closeRequests(ui);
    press(ui, ENTER);
    typeInto(ui, 'hi');

    ui.pressAction('ui_cancel');

    assert.equal(closeRequests(ui), before);
    assert.equal(inputLine(ui), PROMPT);
    assert.equal(ui.keyboardTyping(), 0);
    assert.deepEqual(sent(ui), []);

    ui.pressAction('ui_close_dialog');
    assert.equal(closeRequests(ui), before + 1, 'ui_close_dialog after the line closed closes the window');
  });

  test(`with WASD movement on and ${frame}'s line closed, the pad's ui_cancel closes no window and ui_close_dialog closes it`, async () => {
    const ui = await chatboxWithTheMainModal(frame, 1);
    const before = closeRequests(ui);

    ui.pressAction('ui_cancel');
    assert.equal(closeRequests(ui), before);
    assert.equal(inputLine(ui), PROMPT);

    ui.pressAction('ui_close_dialog');
    assert.equal(closeRequests(ui), before + 1);
    assert.equal(inputLine(ui), PROMPT);
  });

  test(`with WASD movement on, chat_open opens ${frame}'s closed line as Enter does, and tells the client it is typing`, async () => {
    const ui = await chatboxIn(frame, 1);

    ui.pressAction('chat_open');

    assert.equal(inputLine(ui), lineShowing(''));
    assert.equal(ui.keyboardTyping(), 1);
    assert.deepEqual(sent(ui), []);
  });

  test(`with WASD movement on, chat_open on ${frame}'s open line keeps what is typed and sends nothing`, async () => {
    const ui = await chatboxIn(frame, 1);
    press(ui, ENTER);
    typeInto(ui, 'hi');

    ui.pressAction('chat_open');

    assert.equal(inputLine(ui), lineShowing('hi'));
    assert.deepEqual(sent(ui), []);
  });

  test(`with WASD movement off, chat_open puts the pad focus on ${frame}'s chat line, which stays as it is`, async () => {
    const ui = await chatboxIn(frame, 0);
    typeInto(ui, 'hi');

    ui.pressAction('chat_open');

    assert.equal(ui.padFocus(), INPUT_LINE);
    assert.equal(inputLine(ui), lineShowing('hi'));
    assert.equal(ui.keyboardTyping(), null);
  });

  test(`chat_open does nothing on ${frame} before the display name is set`, async () => {
    const ui = await loadTs2Build(BUILD, { builtins: { chat_playername: () => PLAYER } });
    ui.realm({ wasdMovement: 1 });
    ui.open(frame);
    ui.cycles(5);
    ui.open(frame, `${frame}_chat_container`, CHATBOX);
    ui.cycles(5);
    const typing = ui.keyboardTyping();

    ui.pressAction('chat_open');

    assert.equal(ui.keyboardTyping(), typing);
    assert.equal(ui.padFocus(), null);
  });
}

test('with WASD movement on, chat_open on the phone frame puts the pad focus on its chat line, which is always open', async () => {
  const ui = await chatboxIn(MOBILE, 1, { on_mobile: () => 1 });

  ui.pressAction('chat_open');

  assert.equal(ui.padFocus(), INPUT_LINE);
  assert.equal(inputLine(ui), lineShowing('', SEE_THROUGH_TYPED_TAG));
  assert.equal(ui.keyboardTyping(), null);
});

for (const frame of DESKTOP_FRAMES) {
  test(`with WASD movement on, ${frame}'s "Press Enter to chat" stays black when a hover from before the name was set runs after it`, async () => {
    const written = [];
    const ui = await loadTs2Build(BUILD, {
      builtins: {
        chat_playername: () => PLAYER,
        cc_colour_set: (rgb) => { written.push(rgb); },
        if_colour_set: (rgb) => { written.push(rgb); },
      },
    });
    ui.realm({ wasdMovement: 1 });
    ui.open(frame);
    ui.cycles(5);
    ui.open(frame, `${frame}_chat_container`, CHATBOX);
    ui.cycles(5);
    const line = idOf(CHATBOX, INPUT_LINE);

    ui.call(INPUT_LINE_HOVER, line, NO_CHILD, NO_NAME_HOVER_GREY);
    assert.equal(written.at(-1), NO_NAME_HOVER_GREY, 'with no name, a hover greys the line as before');

    ui.state('rift.engine:has_display_name', true);
    ui.cycles(1);
    assert.equal(inputLine(ui), PROMPT);
    const named = written.length;

    ui.call(INPUT_LINE_HOVER, line, NO_CHILD, NO_NAME_HOVER_GREY);
    ui.cycles(1);

    assert.deepEqual(written.slice(named).filter((rgb) => rgb === NO_NAME_HOVER_GREY), []);
  });
}
