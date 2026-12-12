package com.xmusic.verify.accessibility;

import android.app.Activity;
import android.app.Instrumentation;
import android.app.UiAutomation;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction;
import java.io.FileOutputStream;
import java.util.function.Predicate;

/** 使用系统公开的无障碍树和输入通道验收隔离包。 */
public final class PlaybackAccessibilityCheck extends Instrumentation {
    private UiAutomation automation;
    private boolean unknownDuration;

    @Override
    public void onCreate(Bundle args) {
        super.onCreate(args);
        unknownDuration = "true".equals(args.getString("unknownDuration"));
        start();
    }

    @Override
    public void onStart() {
        Bundle result = new Bundle();
        try {
            automation = getUiAutomation();
            Intent intent = new Intent("com.xmusic.app.action.OPEN_CURRENT_TRACK")
                    .setClassName(getTargetContext(), "com.xmusic.app.MainActivity")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivitySync(intent);
            AccessibilityNodeInfo progress = control("播放进度");
            Bitmap screenshot = automation.takeScreenshot();
            require(screenshot != null, "无法保存播放器截图");
            try (FileOutputStream file = getTargetContext().openFileOutput("playback-a11y.png", Context.MODE_PRIVATE)) {
                require(screenshot.compress(Bitmap.CompressFormat.PNG, 100, file), "截图编码失败");
            } finally {
                screenshot.recycle();
            }
            if (unknownDuration) {
                require(!progress.isEnabled(), "时长未知时进度应禁用");
                require(progress.getRangeInfo() == null, "时长未知时不应暴露范围");
                require(!hasAction(progress, AccessibilityAction.ACTION_SET_PROGRESS), "禁用时不应暴露调整动作");
                require(!progress.isFocusable(), "禁用时不能获得键盘焦点");
                require(state(progress).contains("总时长未知，无法调整"), "缺少未知时长说明");
            } else {
                require(progress.isEnabled() && progress.isFocusable(), "进度节点应可聚焦和调整");
                require(Math.abs(getPosition() - 12.5f) < 0.05f, "初始断点应为 12.5 秒");
                require(progress.getRangeInfo().getMax() == 360f, "总时长应为 360 秒");
                require(state(progress).contains("12 秒，共 6 分 0 秒"), "缺少当前时间或总时长说明");
                Rect bounds = new Rect();
                progress.getBoundsInScreen(bounds);
                float density = getTargetContext().getResources().getDisplayMetrics().density;
                require(bounds.height() + 1 >= 48 * density, "进度触控区不足 48 dp");
                requireVisibleText("播控合成音 A", 22 * density);
                requireVisibleText("本地验收", 16 * density);
                requireVisibleText("暂无歌词，点击查看", 16 * density);

                require(hasAction(progress, AccessibilityAction.ACTION_SET_PROGRESS), "缺少系统调整动作");
                Bundle argument = new Bundle();
                argument.putFloat(AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE, 83f);
                require(progress.performAction(AccessibilityAction.ACTION_SET_PROGRESS.getId(), argument),
                        "系统调整动作执行失败");
                expectPosition(83);

                require(control("播放进度").performAction(AccessibilityNodeInfo.ACTION_FOCUS), "键盘聚焦失败");
                press(KeyEvent.KEYCODE_DPAD_RIGHT);
                expectPosition(84);
                press(KeyEvent.KEYCODE_DPAD_LEFT);
                expectPosition(83);
                press(KeyEvent.KEYCODE_MOVE_HOME);
                expectPosition(0);
                press(KeyEvent.KEYCODE_DPAD_LEFT);
                expectPosition(0);
                press(KeyEvent.KEYCODE_MOVE_END);
                expectPosition(360);
                press(KeyEvent.KEYCODE_DPAD_RIGHT);
                expectPosition(360);

                String[] modeCycle = {"列表循环", "单曲循环", "随机播放", "顺序播放", "列表循环"};
                for (int i = 0; i < modeCycle.length; i++) {
                    AccessibilityNodeInfo mode = control("播放模式");
                    require(state(mode).equals(modeCycle[i]), "当前模式应为" + modeCycle[i]);
                    if (i == 0) {
                        press(KeyEvent.KEYCODE_TAB);
                        require(control("播放模式").isFocused(), "Tab 应从进度移动到播放模式");
                        press(KeyEvent.KEYCODE_ENTER);
                    } else if (i + 1 < modeCycle.length) {
                        require(mode.performAction(AccessibilityNodeInfo.ACTION_CLICK), "播放模式切换失败");
                    }
                }

                long began = SystemClock.uptimeMillis();
                float y = bounds.exactCenterY();
                motion(began, MotionEvent.ACTION_DOWN, bounds.exactCenterX(), y);
                motion(began, MotionEvent.ACTION_UP, bounds.exactCenterX(), y);
                require(Math.abs(getPosition() - 180) < 2, "点按进度条应跳到一半");

                began = SystemClock.uptimeMillis();
                motion(began, MotionEvent.ACTION_DOWN, bounds.exactCenterX(), y);
                SystemClock.sleep(45);
                motion(began, MotionEvent.ACTION_MOVE, bounds.left + bounds.width() * 0.6f, y);
                SystemClock.sleep(45);
                motion(began, MotionEvent.ACTION_MOVE, bounds.left + bounds.width() * 0.75f, y);
                SystemClock.sleep(45);
                motion(began, MotionEvent.ACTION_UP, bounds.left + bounds.width() * 0.75f, y);
                float dragged = getPosition();
                require(Math.abs(dragged - 270) < 2, "横向拖动应跳到四分之三处，实际为 " + dragged + " 秒");
            }
            result.putString("stream", unknownDuration ? "\n未知时长无障碍验收通过。\n" : "\n已知时长无障碍验收通过。\n");
            finish(Activity.RESULT_OK, result);
        } catch (Throwable error) {
            result.putString("stream", "\n验收失败：" + android.util.Log.getStackTraceString(error) + "\n");
            finish(Activity.RESULT_CANCELED, result);
        }
    }

    private void press(int code) {
        long now = SystemClock.uptimeMillis();
        require(automation.injectInputEvent(new KeyEvent(now, now, KeyEvent.ACTION_DOWN, code, 0), true),
                "按键注入失败");
        require(automation.injectInputEvent(new KeyEvent(now, now, KeyEvent.ACTION_UP, code, 0), true),
                "按键释放失败");
        SystemClock.sleep(100);
    }

    private void motion(long began, int action, float x, float y) {
        MotionEvent event = MotionEvent.obtain(began, SystemClock.uptimeMillis(), action, x, y, 0);
        event.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        try {
            require(automation.injectInputEvent(event, true), "触摸注入失败");
        } finally {
            event.recycle();
        }
    }

    private void expectPosition(float seconds) {
        long deadline = SystemClock.uptimeMillis() + 2_000;
        float actual;
        do {
            actual = getPosition();
            if (Math.abs(actual - seconds) < 0.05f) return;
            SystemClock.sleep(50);
        } while (SystemClock.uptimeMillis() < deadline);
        throw new AssertionError("预期 " + seconds + " 秒，实际 " + actual + " 秒");
    }

    private float getPosition() {
        AccessibilityNodeInfo.RangeInfo range = control("播放进度").getRangeInfo();
        require(range != null, "找不到进度范围");
        return range.getCurrent();
    }

    private void requireVisibleText(String text, float minimumHeight) {
        Rect bounds = new Rect();
        AccessibilityNodeInfo visible = find(automation.getRootInActiveWindow(), node -> {
            if (!text.contentEquals(String.valueOf(node.getText()))) return false;
            node.getBoundsInScreen(bounds);
            return node.isVisibleToUser() && bounds.height() >= minimumHeight;
        });
        require(visible != null, "文本不可见或被裁切：" + text);
    }

    private AccessibilityNodeInfo control(String description) {
        waitForIdleSync();
        for (int i = 0; i < 40; i++) {
            AccessibilityNodeInfo node = find(automation.getRootInActiveWindow(),
                    item -> description.contentEquals(String.valueOf(item.getContentDescription())));
            if (node != null) return node;
            SystemClock.sleep(200);
        }
        throw new AssertionError("找不到无障碍节点：" + description);
    }

    private static AccessibilityNodeInfo find(AccessibilityNodeInfo node, Predicate<AccessibilityNodeInfo> matches) {
        if (node == null || matches.test(node)) return node;
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo found = find(node.getChild(i), matches);
            if (found != null) return found;
        }
        return null;
    }

    private static boolean hasAction(AccessibilityNodeInfo node, AccessibilityAction action) {
        return node.getActionList().contains(action);
    }

    private static String state(AccessibilityNodeInfo node) {
        CharSequence value = Build.VERSION.SDK_INT >= 30 ? node.getStateDescription()
                : node.getExtras().getCharSequence("androidx.view.accessibility.AccessibilityNodeInfoCompat.STATE_DESCRIPTION_KEY");
        return String.valueOf(value);
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
