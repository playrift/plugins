import { test } from 'node:test';
import assert from 'node:assert/strict';
import { loadTs2Build } from '@playrift/ts2-test-kit';

const BUILD = 'build/ts2-api';
const LAYOUT_CYCLES = 45;

const RESIZABLE = 'toplevel_resizable';
const CLASSIC = 'toplevel_classic';
const MOBILE = 'toplevel_mobile';
const MODAL = 'equipment';
const FLOATING_PANEL = 'ignore';
const HELPER_PANEL = 'ignore';
const CUTSCENE = 'game:cutscene_status';

const STRETCH = { width: 1280, height: 720 };
const STRETCH_FULL_HD = { width: 1920, height: 1080 };
const CLASSIC_SIZE = { width: 800, height: 600 };
const THE_USERS_PHONE = { width: 1119, height: 517, left: 79, right: 79, bottom: 483 };
const THE_USERS_IPHONE = { width: 1044, height: 482, left: 74, right: 74, bottom: 450 };
const A_TALL_PHONE = { width: 2400, height: 1080, left: 0, right: 0, bottom: 1080 };

const FRAMES = [
  { frame: RESIZABLE, size: STRETCH },
  { frame: CLASSIC, size: CLASSIC_SIZE },
  { frame: MOBILE, size: THE_USERS_PHONE, phone: true },
];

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
    safearea_maxy_get: () => phone.bottom,
  };
}

async function frameAt(frame, size, builtins = {}) {
  const ui = await loadTs2Build(BUILD, { width: size.width, height: size.height, builtins });
  ui.open(frame);
  ui.cycles(LAYOUT_CYCLES);
  return ui;
}

function phoneAt(phone) {
  const shown = { ...phone };
  return { shown, opening: frameAt(MOBILE, phone, phoneClient(shown)) };
}

function openFrame({ frame, size, phone }) {
  if (phone) return phoneAt(size).opening;
  return frameAt(frame, size);
}

const hintArea = (ui, frame) => ui.component(frame, `${frame}_pad_hint_area`);

const boxOf = (ui, frame) => {
  const { x, y, width, height } = hintArea(ui, frame).bounds;
  return { x, y, width, height };
};

function settle(ui) {
  ui.cycles(LAYOUT_CYCLES);
}

for (const each of FRAMES) {
  test(`${each.frame} names its pad hint area to the client when it loads`, async () => {
    const ui = await openFrame(each);

    assert.equal(ui.padHintArea(), `${each.frame}_pad_hint_area`);
  });

  test(`${each.frame}'s pad hint area draws nothing, says nothing and lets every click through to the world`, async () => {
    const ui = await openFrame(each);
    const area = hintArea(ui, each.frame);
    const { x, y, width, height } = area.bounds;

    assert.equal(area.hidden, false);
    assert.equal(area.text, '');
    assert.deepEqual(area.options, []);
    assert.deepEqual(area.children, []);
    for (const [pointX, pointY] of [
      [x + 1, y + 1],
      [x + width / 2, y + height / 2],
      [x + width - 2, y + height - 2],
    ]) {
      assert.equal(ui.reachesWorld(pointX, pointY), true, `a click at (${pointX}, ${pointY}) reaches the world`);
    }
  });
}

test('on the stretched frame the pad hint area sits 8 in and 25 down, 2.6 by 1.15 diamonds of an eighth of the canvas height', async () => {
  const ui = await frameAt(RESIZABLE, STRETCH);

  assert.deepEqual(boxOf(ui, RESIZABLE), { x: 8, y: 25, width: 234, height: 104 });
});

test('on the stretched frame the pad hint area grows with the canvas height when the window is resized', async () => {
  const ui = await frameAt(RESIZABLE, STRETCH);

  ui.resize(STRETCH_FULL_HD.width, STRETCH_FULL_HD.height);
  settle(ui);

  assert.deepEqual(boxOf(ui, RESIZABLE), { x: 8, y: 25, width: 351, height: 155 });
});

test('on the classic frame the pad hint area sits 8 in and 25 down, sized from the canvas height', async () => {
  const ui = await frameAt(CLASSIC, CLASSIC_SIZE);

  assert.deepEqual(boxOf(ui, CLASSIC), { x: 8, y: 25, width: 195, height: 86 });
});

for (const { frame, size } of [{ frame: RESIZABLE, size: STRETCH }, { frame: CLASSIC, size: CLASSIC_SIZE }]) {
  test(`on ${frame} the pad hint area moves below a package's helper panel while it is open, and back when it closes`, async () => {
    const ui = await frameAt(frame, size);
    const alone = boxOf(ui, frame);

    ui.open(frame, `${frame}_helper_content`, HELPER_PANEL);
    settle(ui);
    const helper = ui.component(frame, `${frame}_helper_content`).bounds;

    assert.deepEqual(boxOf(ui, frame), { ...alone, y: helper.y + helper.height + 2 });
    assert.deepEqual(ui.component(frame, `${frame}_helper_content`).bounds, helper);

    assert.ok(ui.close(frame, `${frame}_helper_content`));
    settle(ui);

    assert.deepEqual(boxOf(ui, frame), alone);
  });
}

test('on the phone the pad hint area sits at the bottom left, 276 by 108: 4 right of the button column, its bottom on the HUD\'s bottom above the safe area', async () => {
  const ui = await phoneAt(THE_USERS_PHONE).opening;

  assert.deepEqual(boxOf(ui, MOBILE), { x: 141, y: 359, width: 276, height: 108 });
});

test('the phone\'s pad hint area holds the whole hint diamond, 256 by 100 at the hints\' scale of the canvas height over 480', async () => {
  const ui = await phoneAt(A_TALL_PHONE).opening;
  const hud = ui.component(MOBILE, `${MOBILE}_hud_container_back`).bounds;
  const box = boxOf(ui, MOBILE);

  assert.equal(box.width, 576);
  assert.equal(box.height, 225);
  assert.equal(box.y + box.height, hud.y + hud.height);
});

test('on the phone the pad hint area follows the safe area and the canvas height when the screen changes, its bottom edge where it was', async () => {
  const { shown, opening } = phoneAt(THE_USERS_PHONE);
  const ui = await opening;

  Object.assign(shown, THE_USERS_IPHONE);
  ui.resize(THE_USERS_IPHONE.width, THE_USERS_IPHONE.height);
  settle(ui);

  assert.deepEqual(boxOf(ui, MOBILE), { x: 136, y: 334, width: 257, height: 100 });
});

for (const { what, slot, panel } of [
  { what: 'a main modal', slot: 'mainmodal', panel: MODAL },
  { what: 'the floater (the world map)', slot: 'floater', panel: FLOATING_PANEL },
]) {
  test(`on the phone the pad hint area moves to the top left while ${what} holds something, and back to the bottom left after`, async () => {
    const ui = await phoneAt(THE_USERS_PHONE).opening;

    ui.open(MOBILE, `${MOBILE}_${slot}`, panel);
    settle(ui);

    assert.deepEqual(boxOf(ui, MOBILE), { x: 141, y: 6, width: 276, height: 108 });

    assert.ok(ui.close(MOBILE, `${MOBILE}_${slot}`));
    settle(ui);

    assert.deepEqual(boxOf(ui, MOBILE), { x: 141, y: 359, width: 276, height: 108 });
  });
}

test('on the phone the pad hint area hides in a cutscene and shows again after it', async () => {
  const ui = await phoneAt(THE_USERS_PHONE).opening;

  ui.state(CUTSCENE, 1);
  settle(ui);

  assert.equal(hintArea(ui, MOBILE).hidden, true);

  ui.state(CUTSCENE, 0);
  settle(ui);

  assert.equal(hintArea(ui, MOBILE).hidden, false);
});
