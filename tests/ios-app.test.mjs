import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import sharp from 'sharp';

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const LIVE = 'https://charlotte-3ts.pages.dev';

function readJson(rel) {
  return JSON.parse(fs.readFileSync(path.join(root, rel), 'utf8'));
}

async function pixel(rel, x, y) {
  const { data, info } = await sharp(path.join(root, rel)).raw().toBuffer({ resolveWithObject: true });
  const i = (y * info.width + x) * info.channels;
  return [data[i], data[i + 1], data[i + 2]];
}

test('capacitor config points at the live site', () => {
  const cfg = readJson('capacitor.config.json');
  assert.equal(cfg.appId, 'com.charlotte.luke');
  assert.equal(cfg.appName, 'Charlotte & Luke');
  assert.equal(cfg.server.url, LIVE);
  assert.ok(cfg.server.allowNavigation.includes('charlotte-3ts.pages.dev'));
  assert.equal(cfg.server.cleartext, false);
  assert.ok(fs.existsSync(path.join(root, cfg.webDir)), 'webDir is missing');
  assert.ok(fs.existsSync(path.join(root, cfg.webDir, 'index.html')), 'fallback page is missing');
});

test('capacitor ios project exists with the right bundle id', () => {
  assert.ok(fs.existsSync(path.join(root, 'ios/App/App/AppDelegate.swift')));
  assert.ok(fs.existsSync(path.join(root, 'ios/App/App.xcodeproj/project.pbxproj')));
  // Capacitor 8 uses Swift Package Manager, not CocoaPods: no .xcworkspace, no Podfile.
  assert.ok(!fs.existsSync(path.join(root, 'ios/App/App.xcworkspace')), 'SPM project must not have an .xcworkspace');
  assert.ok(!fs.existsSync(path.join(root, 'ios/App/Podfile')), 'SPM project must not have a Podfile');
  const pbx = fs.readFileSync(path.join(root, 'ios/App/App.xcodeproj/project.pbxproj'), 'utf8');
  assert.ok(pbx.includes('com.charlotte.luke'), 'Xcode project has the wrong bundle id');
  assert.ok(pbx.includes('CapApp-SPM'), 'Xcode project is not linked to the CapApp-SPM package');
  const plist = fs.readFileSync(path.join(root, 'ios/App/App/Info.plist'), 'utf8');
  assert.ok(plist.includes('Charlotte &amp; Luke'), 'Info.plist display name is wrong');
});

test('this branch is ios only: no android or tauri projects', () => {
  assert.ok(!fs.existsSync(path.join(root, 'android')), 'android/ must not be on the ios branch');
  assert.ok(!fs.existsSync(path.join(root, 'src-tauri')), 'src-tauri/ must not be on the ios branch');
});

test('app icon is the real site icon, not the capacitor placeholder', async () => {
  const rel = 'ios/App/App/Assets.xcassets/AppIcon.appiconset/AppIcon-512@2x.png';
  const meta = await sharp(path.join(root, rel)).metadata();
  assert.equal(meta.width, 1024);
  assert.equal(meta.height, 1024);
  // Site icon: navy corner, gold heart in the middle. The old placeholder was all white.
  assert.deepEqual(await pixel(rel, 0, 0), [13, 44, 68]);
  assert.deepEqual(await pixel(rel, 512, 512), [246, 211, 101]);
});

test('splash screen is the real site splash, not the white placeholder', async () => {
  const set = 'ios/App/App/Assets.xcassets/Splash.imageset';
  const contents = readJson(path.join(set, 'Contents.json'));
  const names = contents.images.map((img) => img.filename);
  assert.ok(names.includes('Default@1x~universal~anyany.png'));
  assert.ok(names.includes('Default@1x~universal~anyany-dark.png'));
  assert.ok(!fs.existsSync(path.join(root, set, 'splash-2732x2732.png')), 'old white placeholder splash is still there');
  for (const name of ['Default@1x~universal~anyany.png', 'Default@1x~universal~anyany-dark.png']) {
    const meta = await sharp(path.join(root, set, name)).metadata();
    assert.equal(meta.width, 2732);
    assert.equal(meta.height, 2732);
    // Navy background, gold heart in the middle — not white, not black.
    const corner = await pixel(path.join(set, name), 0, 0);
    assert.ok(corner[2] > corner[0], `splash ${name} corner is not navy: ${corner}`);
    assert.deepEqual(await pixel(path.join(set, name), 1366, 1366), [246, 211, 101]);
  }
});

test('APPS.md documents the ios-only build and the free apple id route', () => {
  const md = fs.readFileSync(path.join(root, 'APPS.md'), 'utf8');
  assert.ok(md.includes('## iOS'), 'APPS.md is missing the iOS section');
  assert.ok(/free Apple ID/i.test(md), 'APPS.md must say a free Apple ID is enough');
  assert.ok(md.includes('App.xcodeproj'), 'APPS.md must say to open the .xcodeproj (Capacitor 8 uses SPM, no .xcworkspace)');
  assert.ok(md.includes('com.charlotte.luke'), 'APPS.md must name the bundle id');
  assert.ok(!md.includes('| `android/`'), 'APPS.md must not list android/ in its Files table');
  assert.ok(!md.includes('| `src-tauri/`'), 'APPS.md must not list src-tauri/ in its Files table');
});
