package app.dockclock;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.FrameLayout;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONException;

import java.io.IOException;
import java.util.EnumMap;
import java.util.Objects;

public final class MainActivity extends Activity {
    private static final int BACKGROUND = 0xFF111018;
    private static final int SURFACE = 0xFF1B1824;
    private static final int STROKE = 0xFF353042;
    private static final int INK = 0xFFF6F0FC;
    private static final int MUTED = 0xFFC3B9D0;
    private static final int ACCENT = 0xFFE0D2FF;

    private ClockPreferences preferences;
    private ClockView preview;
    private TextView paletteButton;
    private TextView cityButton;
    private TextView chargeStatus;
    private TextView instantSummary;
    private Switch instantToggle;
    private final EnumMap<ClockPreferences.Family, TextView> familyTabs =
            new EnumMap<>(ClockPreferences.Family.class);
    private final EnumMap<ClockPreferences.Family, LinearLayout> familyOptions =
            new EnumMap<>(ClockPreferences.Family.class);
    private final EnumMap<ClockPreferences.Face, FaceOption> faceOptions =
            new EnumMap<>(ClockPreferences.Face.class);
    private boolean requestingOverlay;
    private boolean updating;
    private Thread updateCheck;
    private AlertDialog updateProgress;

    private final BroadcastReceiver batteryChanges = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            showCharge(PowerState.from(intent));
        }
    };

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        preferences = new ClockPreferences(this);
        requestingOverlay = state != null && state.getBoolean("requesting_overlay");
        setContentView(createScreen());
        UpdateFeed.schedule(this);
        openFromNotification();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        openFromNotification();
    }

    @Override
    protected void onStart() {
        super.onStart();
        PowerState.register(this, batteryChanges, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        showCharge(PowerState.current(this));
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (requestingOverlay) {
            requestingOverlay = false;
            if (Settings.canDrawOverlays(this)) enableInstant();
        } else if (preferences.instant() && !ChargingService.isRunning()) {
            ChargingService.start(this);
        }
        refreshInstant();
        showFace();
    }

    @Override
    protected void onStop() {
        unregisterReceiver(batteryChanges);
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        if (updateCheck != null) updateCheck.interrupt();
        if (updateProgress != null) updateProgress.dismiss();
        super.onDestroy();
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        state.putBoolean("requesting_overlay", requestingOverlay);
        super.onSaveInstanceState(state);
    }

    private View createScreen() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setBackgroundColor(BACKGROUND);
        scroll.setOnApplyWindowInsetsListener((view, insets) -> {
            if (Build.VERSION.SDK_INT >= 30) {
                Insets safe = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                scroll.setPadding(safe.left, safe.top, safe.right, safe.bottom);
            } else {
                // Older versions fit the decor to system bars before laying out this view.
                scroll.setPadding(0, 0, 0, 0);
            }
            return insets;
        });
        FrameLayout centered = new FrameLayout(this);
        scroll.addView(centered, new ScrollView.LayoutParams(-1, -2));
        LinearLayout page = new LinearLayout(this) {
            @Override
            protected void onMeasure(int widthSpec, int heightSpec) {
                int width = Math.min(dp(510), MeasureSpec.getSize(widthSpec));
                super.onMeasure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY), heightSpec);
            }
        };
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(21), dp(14), dp(21), dp(22));
        centered.addView(page, new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL));
        page.addView(topBar(), new LinearLayout.LayoutParams(-1, dp(43)));
        add(page, label("待机时钟", 34, INK, "sans-serif-medium"), 14);
        add(page, hero(), 15);

        add(page, facePicker(), 12);
        cityButton = label("", 15, ACCENT, "sans-serif-medium");
        cityButton.setMinHeight(dp(48));
        cityButton.setGravity(Gravity.CENTER_VERTICAL);
        cityButton.setPadding(dp(14), dp(8), dp(14), dp(8));
        cityButton.setBackground(touch(shape(SURFACE, 14, STROKE)));
        cityButton.setFocusable(true);
        cityButton.setOnClickListener(view -> chooseCity());
        add(page, cityButton, 10);

        add(page, label("充电启动", 22, INK, "sans-serif-medium"), 24);
        LinearLayout options = column();
        options.setBackground(shape(SURFACE, 20, STROKE));
        options.setClipToOutline(true);
        options.addView(screenSaverRow());
        divider(options);
        LinearLayout instant = row();
        instant.setPadding(dp(16), dp(12), dp(13), dp(12));
        instantSummary = label("", 13, MUTED, "sans-serif");
        addToggleLabel(instant, "无线充电即亮", instantSummary);
        instantToggle = createSwitch("无线充电即亮", false);
        instantToggle.setOnCheckedChangeListener((button, enabled) -> {
            if (updating) return;
            if (enabled) requestInstant();
            else {
                preferences.setInstant(false);
                ChargingService.stop(this);
                refreshInstant();
            }
        });
        instant.addView(instantToggle, new LinearLayout.LayoutParams(-2, dp(48)));
        options.addView(instant, new LinearLayout.LayoutParams(-1, -2));
        divider(options);
        LinearLayout night = row();
        night.setPadding(dp(16), dp(12), dp(13), dp(12));
        addToggleLabel(night, "暗光模式", label("光线变暗时调低亮度，切换夜间配色", 13, MUTED, "sans-serif"));
        Switch nightToggle = createSwitch("暗光模式", preferences.night());
        nightToggle.setOnCheckedChangeListener((button, enabled) -> preferences.setNight(enabled));
        night.addView(nightToggle, new LinearLayout.LayoutParams(-2, dp(48)));
        options.addView(night, new LinearLayout.LayoutParams(-1, -2));
        add(page, options, 12);

        add(page, updateRow(), 16);
        return scroll;
    }

    private View updateRow() {
        LinearLayout item = row();
        item.setPadding(dp(16), dp(15), dp(16), dp(15));
        item.setBackground(touch(shape(SURFACE, 16, STROKE)));
        addToggleLabel(item, "版本更新", label("当前版本  " + UpdateFeed.installed(this).versionName,
                13, MUTED, "sans-serif"));
        item.addView(label("查看  ›", 14, ACCENT, "sans-serif-medium"));
        item.setOnClickListener(view -> showUpdates());
        item.setFocusable(true);
        return item;
    }

    private View topBar() {
        LinearLayout bar = row();
        ImageView mark = new ImageView(this);
        mark.setImageResource(R.drawable.ic_launcher);
        mark.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        bar.addView(mark, new LinearLayout.LayoutParams(dp(33), dp(33)));
        TextView title = label("靠岸", 17, INK, "sans-serif-medium");
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(0, -2, 1);
        titleParams.leftMargin = dp(8);
        bar.addView(title, titleParams);
        chargeStatus = label("", 12, MUTED, "sans-serif-medium");
        chargeStatus.setGravity(Gravity.CENTER);
        chargeStatus.setPadding(dp(12), 0, dp(12), 0);
        bar.addView(chargeStatus, new LinearLayout.LayoutParams(-2, dp(30)));
        return bar;
    }

    private View hero() {
        FrameLayout hero = new FrameLayout(this);
        hero.setBackground(shape(0xFF080710, 24, STROKE));
        hero.setClipToOutline(true);
        preview = new ClockView(this, true);
        FrameLayout.LayoutParams previewParams = new FrameLayout.LayoutParams(-1, dp(157), Gravity.TOP);
        previewParams.setMargins(dp(2), dp(6), dp(2), 0);
        hero.addView(preview, previewParams);
        paletteButton = label("配色", 13, INK, "sans-serif-medium");
        paletteButton.setGravity(Gravity.CENTER);
        paletteButton.setPadding(dp(13), 0, dp(13), 0);
        paletteButton.setOnClickListener(view -> choosePalette());
        paletteButton.setFocusable(true);
        FrameLayout.LayoutParams paletteAction = new FrameLayout.LayoutParams(-2, dp(48), Gravity.START | Gravity.BOTTOM);
        paletteAction.setMargins(dp(11), 0, 0, dp(10));
        hero.addView(paletteButton, paletteAction);
        TextView expand = label("⤢  全屏预览", 13, INK, "sans-serif-medium");
        expand.setGravity(Gravity.CENTER);
        expand.setContentDescription(getString(R.string.open_preview));
        expand.setPadding(dp(13), 0, dp(13), 0);
        expand.setBackground(touch(shape(0xFF211C2B, 20, STROKE)));
        expand.setOnClickListener(view -> startActivity(ClockActivity.intent(this, false)));
        expand.setFocusable(true);
        FrameLayout.LayoutParams action = new FrameLayout.LayoutParams(-2, dp(48), Gravity.END | Gravity.BOTTOM);
        action.setMargins(0, 0, dp(11), dp(10));
        hero.addView(expand, action);
        hero.setLayoutParams(new LinearLayout.LayoutParams(-1, dp(217)));
        return hero;
    }

    private View facePicker() {
        LinearLayout picker = column();
        LinearLayout categories = row();
        categories.setPadding(dp(3), dp(3), dp(3), dp(3));
        categories.setBackground(shape(SURFACE, 14, STROKE));
        picker.addView(categories, new LinearLayout.LayoutParams(-1, -2));
        for (ClockPreferences.Family family : ClockPreferences.Family.values()) {
            TextView tab = label(family.title, 14, MUTED, "sans-serif-medium");
            tab.setGravity(Gravity.CENTER);
            tab.setFocusable(true);
            tab.setOnClickListener(view -> {
                preferences.setFace(preferences.face(family));
                showFace();
            });
            categories.addView(tab, new LinearLayout.LayoutParams(0, dp(44), 1));
            familyTabs.put(family, tab);

            LinearLayout group = column();
            LinearLayout faceRow = null;
            int position = 0;
            for (ClockPreferences.Face face : ClockPreferences.Face.values()) {
                if (face.family != family) continue;
                if (position % 2 == 0) {
                    faceRow = row();
                    add(group, faceRow, 8);
                }
                FaceOption option = new FaceOption(face);
                LinearLayout.LayoutParams space = new LinearLayout.LayoutParams(0, -2, 1);
                if (position % 2 == 0) space.setMarginEnd(dp(8));
                faceRow.addView(option, space);
                faceOptions.put(face, option);
                position++;
            }
            familyOptions.put(family, group);
            picker.addView(group, new LinearLayout.LayoutParams(-1, -2));
        }
        return picker;
    }

    private void chooseCity() {
        ClockPreferences.Face face = preferences.face();
        ClockPreferences.City[] cities = ClockPreferences.City.values();
        String[] names = new String[cities.length];
        for (int i = 0; i < cities.length; i++) names[i] = cities[i].title;
        new AlertDialog.Builder(this)
                .setTitle(face == ClockPreferences.Face.DUAL_ZONE ? "第二时区" : "表盘城市")
                .setSingleChoiceItems(names, preferences.city(face).ordinal(), (dialog, which) -> {
                    preferences.setCity(face, cities[which]);
                    showFace();
                    dialog.dismiss();
                })
                .setNegativeButton("关闭", null)
                .show();
    }

    private void choosePalette() {
        ClockPreferences.Face face = preferences.face();
        ClockPalette selected = preferences.palette(face);
        ClockPalette.Preset[] presets = ClockPalette.Preset.values();
        String[] names = new String[presets.length];
        int checked = -1;
        for (int i = 0; i < presets.length; i++) {
            names[i] = presets[i].title;
            if (Objects.equals(presets[i].palette, selected)) checked = i;
        }
        new AlertDialog.Builder(this)
                .setTitle(face.title + " 配色")
                .setSingleChoiceItems(names, checked, (dialog, which) -> {
                    preferences.setPalette(face, presets[which].palette);
                    showFace();
                    dialog.dismiss();
                })
                .setNeutralButton("自定义", (dialog, which) -> editPalette(face, selected))
                .setNegativeButton("关闭", null)
                .show();
    }

    private void editPalette(ClockPreferences.Face face, ClockPalette selected) {
        ClockPalette initial = selected == null
                ? new ClockPalette(0xFFF3F5F2, face.accent, ClockView.defaultBackdrop(face)) : selected;
        ClockView sample = new ClockView(this, true);
        sample.setPower(PowerState.current(this));
        sample.setAppearance(face, initial, preferences.city(face));
        LinearLayout fields = column();
        fields.setPadding(dp(20), dp(10), dp(20), dp(12));
        fields.addView(sample, new LinearLayout.LayoutParams(-1, dp(122)));
        EditText foreground = colorField(fields, "时间颜色", initial.primary(),
                new int[]{0xFFF3F5F2, 0xFFFFDEC2, 0xFFCBC8FF, 0xFFBDE9FF, 0xFFE1FCBB, 0xFF242629});
        EditText accent = colorField(fields, "点缀颜色", initial.accent(),
                new int[]{0xFF67EBAC, 0xFFF5A652, 0xFF8FB6FF, 0xFFC3A1FF, 0xFFFF8196, 0xFF286749});
        EditText background = colorField(fields, "背景颜色", initial.background(),
                new int[]{0xFF000000, 0xFF092016, 0xFF0C1A2D, 0xFF24132B, 0xFF2B110F, 0xFFF4EADD});

        TextWatcher livePreview = new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence value, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence value, int start, int before, int count) {}

            @Override
            public void afterTextChanged(Editable ignored) {
                ClockPalette draft = readPalette(foreground, accent, background, false);
                if (draft != null) sample.setAppearance(face, draft, preferences.city(face));
            }
        };
        for (EditText input : new EditText[]{foreground, accent, background}) {
            input.addTextChangedListener(livePreview);
        }
        ScrollView scroll = new ScrollView(this);
        scroll.addView(fields);
        fields.setFocusableInTouchMode(true);
        fields.requestFocus();
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("自定义配色")
                .setView(scroll)
                .setPositiveButton("保存", null)
                .setNegativeButton("取消", null)
                .show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            ClockPalette draft = readPalette(foreground, accent, background, true);
            if (draft == null) return;
            if (ClockPalette.contrast(draft.primary(), draft.background()) < 3) {
                foreground.setError("请换一个对比更清楚的时间颜色");
                return;
            }
            if (ClockPalette.contrast(draft.accent(), draft.background()) < 3) {
                accent.setError("请换一个对比更清楚的点缀颜色");
                return;
            }
            preferences.setPalette(face, draft);
            showFace();
            dialog.dismiss();
        });
    }

    private EditText colorField(LinearLayout fields, String title, int current, int[] choices) {
        LinearLayout header = row();
        TextView name = label(title, 15, INK, "sans-serif-medium");
        header.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setTextSize(14);
        input.setTypeface(Typeface.MONOSPACE);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(7)});
        input.setSelectAllOnFocus(true);
        input.setContentDescription(title);
        input.setText(ClockPalette.format(current));
        header.addView(input, new LinearLayout.LayoutParams(dp(110), dp(48)));
        add(fields, header, 7);

        LinearLayout swatches = row();
        for (int color : choices) {
            FrameLayout target = new FrameLayout(this);
            View dot = new View(this);
            dot.setBackground(shape(color, 100, 0xFF62576D));
            target.addView(dot, new FrameLayout.LayoutParams(dp(25), dp(25), Gravity.CENTER));
            target.setContentDescription(title + " " + ClockPalette.format(color));
            target.setBackground(touch(shape(0x00000000, 12, 0)));
            target.setFocusable(true);
            target.setOnClickListener(view -> input.setText(ClockPalette.format(color)));
            swatches.addView(target, new LinearLayout.LayoutParams(0, dp(44), 1));
        }
        fields.addView(swatches, new LinearLayout.LayoutParams(-1, -2));
        return input;
    }

    private ClockPalette readPalette(EditText foreground, EditText accent, EditText background, boolean showError) {
        EditText[] fields = {foreground, accent, background};
        int[] colors = new int[fields.length];
        for (int i = 0; i < fields.length; i++) {
            try {
                colors[i] = ClockPalette.parse(fields[i].getText().toString());
            } catch (IllegalArgumentException ignored) {
                if (showError) fields[i].setError("请输入 6 位十六进制颜色");
                return null;
            }
        }
        return new ClockPalette(colors[0], colors[1], colors[2]);
    }

    private View screenSaverRow() {
        LinearLayout item = row();
        item.setPadding(dp(16), dp(12), dp(16), dp(12));
        item.setForeground(touch(shape(0x00000000, 0, 0)));
        addToggleLabel(item, "系统屏保", label("在系统里选「靠岸时钟」，充电时闲置启动", 13, MUTED, "sans-serif"));
        TextView action = label("设置  ›", 14, ACCENT, "sans-serif-medium");
        item.addView(action, new LinearLayout.LayoutParams(-2, -2));
        item.setOnClickListener(view -> openDreamSettings());
        item.setFocusable(true);
        return item;
    }

    private void openDreamSettings() {
        try {
            startActivity(new Intent(Settings.ACTION_DREAM_SETTINGS));
        } catch (ActivityNotFoundException e) {
            try {
                startActivity(new Intent(Settings.ACTION_DISPLAY_SETTINGS));
                message("在显示设置中搜索「屏保」");
            } catch (ActivityNotFoundException ignored) {
                message("这台设备没有提供屏保设置入口");
            }
        }
    }

    private void requestInstant() {
        if (Settings.canDrawOverlays(this)) {
            enableInstant();
            return;
        }
        refreshInstant();
        requestingOverlay = true;
        try {
            startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + getPackageName())));
        } catch (ActivityNotFoundException e) {
            requestingOverlay = false;
            message("这台设备没有提供「显示在其他应用上层」设置");
        }
    }

    private void enableInstant() {
        preferences.setInstant(true);
        if (!ChargingService.start(this)) {
            preferences.setInstant(false);
            message("无线充电监听未能启动");
        } else requestNotificationPermission();
        refreshInstant();
    }

    private void requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 21);
        }
    }

    private void openFromNotification() {
        if (!UpdateJobService.OPEN_UPDATES.equals(getIntent().getAction())) return;
        getIntent().setAction(null);
        checkForUpdate();
    }

    private void showUpdates() {
        boolean configured = !UpdateFeed.source(this).isEmpty();
        new AlertDialog.Builder(this)
                .setTitle("版本更新")
                .setMessage(configured ? "联网后由系统每天安排版本检查。发现新版时会发送通知。"
                        : "配置 HTTPS 更新源后，每天检查新版并发送通知。")
                .setPositiveButton(configured ? "检查更新" : "设置更新源",
                        (dialog, which) -> { if (configured) checkForUpdate(); else editUpdateSource(); })
                .setNeutralButton(configured ? "更改更新源" : null, (dialog, which) -> editUpdateSource())
                .setNegativeButton("关闭", null)
                .show();
    }

    private void editUpdateSource() {
        EditText input = new EditText(this);
        input.setSingleLine();
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        input.setHint("https://example.com/latest.json");
        input.setText(UpdateFeed.source(this));
        FrameLayout field = new FrameLayout(this);
        field.setPadding(dp(22), dp(8), dp(22), 0);
        field.addView(input, new FrameLayout.LayoutParams(-1, -2));
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("更新源")
                .setMessage("填写发布方提供的版本清单链接。留空会关闭更新检查。")
                .setView(field)
                .setPositiveButton("保存", null)
                .setNegativeButton("取消", null)
                .show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            String source = input.getText().toString().trim();
            try {
                if (!source.isEmpty()) source = UpdateFeed.https(source);
            } catch (IllegalArgumentException e) {
                input.setError("请输入有效的 HTTPS 链接");
                return;
            }
            UpdateFeed.saveSource(this, source);
            dialog.dismiss();
            if (!source.isEmpty()) requestNotificationPermission();
        });
    }

    private void checkForUpdate() {
        if (updateCheck != null) return;
        String source = UpdateFeed.source(this);
        if (source.isEmpty()) {
            showUpdates();
            return;
        }
        updateProgress = new AlertDialog.Builder(this).setMessage("正在检查更新…")
                .setCancelable(false).show();
        updateCheck = new Thread(() -> {
            UpdateFeed.Release release;
            try {
                release = UpdateFeed.load(source);
            } catch (IOException | JSONException | IllegalArgumentException e) {
                release = null;
            }
            UpdateFeed.Release result = release;
            runOnUiThread(() -> finishUpdateCheck(source, result));
        }, "dockclock-manual-update");
        updateCheck.start();
    }

    private void finishUpdateCheck(String source, UpdateFeed.Release release) {
        updateCheck = null;
        if (isDestroyed() || isFinishing()) return;
        updateProgress.dismiss();
        updateProgress = null;
        if (!source.equals(UpdateFeed.source(this))) return;
        if (release == null) {
            message("暂时无法读取更新源，请检查网络和链接");
        } else if (!UpdateFeed.isNew(this, release)) {
            message("当前已是最新版本");
        } else {
            new AlertDialog.Builder(this)
                    .setTitle("发现新版本 " + release.version())
                    .setMessage(release.notes().trim().isEmpty() ? "前往发布页面查看详情。" : release.notes())
                    .setPositiveButton("打开发布页", (dialog, which) -> {
                        try {
                            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(release.page())));
                        } catch (ActivityNotFoundException e) {
                            message("没有可打开发布页面的应用");
                        }
                    })
                    .setNegativeButton("稍后", null)
                    .show();
        }
    }

    private void refreshInstant() {
        updating = true;
        boolean allowed = Settings.canDrawOverlays(this);
        boolean enabled = preferences.instant() && allowed;
        instantToggle.setChecked(enabled);
        instantSummary.setText(allowed ? "锁屏时接上无线充电，唤出时钟"
                : "需允许「显示在其他应用上层」");
        updating = false;
    }

    private void showCharge(PowerState power) {
        preview.setPower(power);
        chargeStatus.setText(power.wireless() ? "无线充电中" : power.connected() ? "有线充电中" : "未接电源");
        chargeStatus.setTextColor(power.wireless() ? 0xFFC9F2D1 : MUTED);
        chargeStatus.setBackground(shape(power.wireless() ? 0xFF1E3229 : SURFACE, 18,
                power.wireless() ? 0xFF355342 : STROKE));
    }

    private void showFace() {
        ClockPreferences.Face selected = preferences.face();
        ClockPalette palette = preferences.palette(selected);
        ClockPreferences.City city = preferences.city(selected);
        preview.setAppearance(selected, palette, city);
        paletteButton.setText("配色  ›");
        int accent = palette == null ? selected.accent : palette.accent();
        int foreground = ClockPalette.mix(INK, accent, .34f);
        paletteButton.setTextColor(foreground);
        paletteButton.setBackground(touch(shape(0xFF211C2B, 20, ClockPalette.mix(STROKE, accent, .42f))));
        cityButton.setVisibility(selected.hasCity() ? View.VISIBLE : View.GONE);
        if (selected.hasCity()) {
            int label = selected == ClockPreferences.Face.DUAL_ZONE ? R.string.second_zone_choice : R.string.city_choice;
            cityButton.setText(getString(label, city.title));
        }
        for (ClockPreferences.Family family : ClockPreferences.Family.values()) {
            boolean active = family == selected.family;
            TextView tab = familyTabs.get(family);
            tab.setSelected(active);
            tab.setTextColor(active ? ACCENT : MUTED);
            tab.setBackground(touch(shape(active ? 0xFF352945 : SURFACE, 11, 0)));
            familyOptions.get(family).setVisibility(active ? View.VISIBLE : View.GONE);
        }
        faceOptions.forEach((face, option) -> option.select(face == selected));
    }

    private void addToggleLabel(LinearLayout row, String title, TextView summary) {
        LinearLayout labels = column();
        labels.setPadding(0, 0, dp(10), 0);
        labels.addView(label(title, 16, INK, "sans-serif-medium"));
        add(labels, summary, 4);
        row.addView(labels, new LinearLayout.LayoutParams(0, -2, 1));
    }

    private Switch createSwitch(String title, boolean checked) {
        Switch toggle = new Switch(this);
        int[][] states = {{android.R.attr.state_checked}, {}};
        toggle.setThumbTintList(new ColorStateList(states, new int[]{ACCENT, 0xFFB6AFC4}));
        toggle.setTrackTintList(new ColorStateList(states, new int[]{0xFF8067AA, 0xFF554D64}));
        toggle.setContentDescription(title);
        toggle.setChecked(checked);
        return toggle;
    }

    private void divider(LinearLayout container) {
        View line = new View(this);
        line.setBackgroundColor(STROKE);
        LinearLayout.LayoutParams margin = new LinearLayout.LayoutParams(-1, dp(1));
        margin.setMarginStart(dp(16));
        margin.setMarginEnd(dp(16));
        container.addView(line, margin);
    }

    private void add(LinearLayout container, View child, int top) {
        ViewGroup.LayoutParams previous = child.getLayoutParams();
        LinearLayout.LayoutParams params = previous instanceof LinearLayout.LayoutParams
                ? (LinearLayout.LayoutParams) previous : new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(top);
        container.addView(child, params);
    }

    private TextView label(String value, int size, int color, String font) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setTypeface(Typeface.create(font, Typeface.NORMAL));
        view.setIncludeFontPadding(false);
        return view;
    }

    private LinearLayout row() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        return row;
    }

    private LinearLayout column() {
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        return column;
    }

    private GradientDrawable shape(int color, int radius, int border) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(color);
        bg.setCornerRadius(dp(radius));
        if (border != 0) bg.setStroke(dp(1), border);
        return bg;
    }

    private RippleDrawable touch(GradientDrawable bg) {
        return new RippleDrawable(ColorStateList.valueOf(0x33E0D2FF), bg, null);
    }

    private int dp(float size) {
        return Math.round(getResources().getDisplayMetrics().density * size);
    }

    private void message(String text) {
        Toast.makeText(this, text, Toast.LENGTH_LONG).show();
    }

    private final class FaceOption extends LinearLayout {
        private final ClockPreferences.Face face;
        private final TextView checked;

        FaceOption(ClockPreferences.Face face) {
            super(MainActivity.this);
            this.face = face;
            setGravity(Gravity.CENTER_VERTICAL);
            setPadding(dp(12), dp(12), dp(10), dp(12));
            View sample = new View(MainActivity.this);
            sample.setBackground(shape(face.accent, 5, 0));
            addView(sample, new LayoutParams(dp(7), dp(33)));
            LinearLayout labels = column();
            labels.addView(label(face.title, 17, INK, "sans-serif-medium"));
            add(labels, label(face.subtitle, 12, MUTED, "sans-serif"), 4);
            LayoutParams labelSpace = new LayoutParams(0, -2, 1);
            labelSpace.setMarginStart(dp(9));
            addView(labels, labelSpace);
            checked = label("✓", 15, face.accent, "sans-serif-medium");
            checked.setGravity(Gravity.CENTER);
            addView(checked, new LayoutParams(dp(20), -1));
            setFocusable(true);
            setContentDescription(face.title + "，" + face.subtitle);
            setOnClickListener(view -> {
                preferences.setFace(face);
                showFace();
            });
        }

        void select(boolean active) {
            setSelected(active);
            int red = Color.red(face.accent);
            int green = Color.green(face.accent);
            int blue = Color.blue(face.accent);
            int fill = Color.rgb(red / 4, green / 4, blue / 4);
            int border = Color.rgb(red / 2, green / 2, blue / 2);
            setBackground(touch(shape(active ? fill : SURFACE, 15, active ? border : STROKE)));
            checked.setVisibility(active ? VISIBLE : INVISIBLE);
        }
    }
}
