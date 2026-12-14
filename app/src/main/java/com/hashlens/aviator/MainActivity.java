package com.hashlens.aviator;

import android.Manifest;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.ContentValues;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Environment;
import android.provider.MediaStore;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.InputFilter;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.PickVisualMediaRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.FileProvider;

import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;

import java.io.InputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Pattern;

public class MainActivity extends AppCompatActivity {

    private static final int BG = Color.rgb(9, 13, 21);
    private static final int CARD = Color.rgb(19, 27, 39);
    private static final int CARD2 = Color.rgb(25, 36, 51);
    private static final int BLUE = Color.rgb(67, 145, 255);
    private static final int CYAN = Color.rgb(55, 211, 226);
    private static final int GREEN = Color.rgb(63, 211, 151);
    private static final int AMBER = Color.rgb(245, 185, 80);
    private static final int RED = Color.rgb(255, 107, 107);
    private static final int MUTED = Color.rgb(143, 158, 180);
    private static final int WHITE = Color.rgb(239, 244, 252);

    private static final String PRIVACY_URL = "https://decryptor.net/privacy-policy/";

    // Shared validation rule for SHA-256 fingerprints used by Inspect and Compare.
    private static final Pattern HEX_ONLY = Pattern.compile("(?i)^[0-9a-f]{64}$");


    private static final int REQ_MEDIA = 7710;
    private static final int QUICK_LIMIT = 20;
    private static final int LIB_LIMIT = 500;
    private static final int QUICK_HITS = 20;
    private static final long QUICK_MS = 30000L;

    private EditText hashInput, compareInput, digestInput;
    private TextView statusText, ocrText, resultTitle, resultBody;
    private TextView imageMeta, scanCounter, ocrSummary;
    private TextView accessTitle, accessBody, accessCount;
    private TextView byteGrid, compareOut, digestOut;
    private TextView feedCount;
    private Button accessAction;
    private ProgressBar accessProgress;
    private LinearLayout accessCard, resultsContainer, frequencyBars, historyContainer, hashFeed;
    private FrameLayout previewFrame;
    private ImageView previewImage;
    private View scanLine;
    private ScrollView pageScroll;
    private LinearLayout overlay;
    private TextView onGlyph, onTitle, onBody, onDots, onNext, onBack, onAllow;
    private ImageView onIcon;
    private TextRecognizer recognizer;
    private ObjectAnimator scanAnimator;
    private final List<String> recent = new ArrayList<>();
    private ActivityResultLauncher<PickVisualMediaRequest> imagePicker;
    private ActivityResultLauncher<String[]> filePicker;
    private int imagesScanned = 0;
    private int hashesFound = 0;
    private int onStep = 0;
    private volatile boolean indexing = false;
    private String inspectedHash = "";
    private boolean autoFilled = false;
    private boolean silentInspect = false;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);
        getWindow().getDecorView().setSystemUiVisibility(0);
        Prefs.init(this);
        recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
        imagePicker = registerForActivityResult(
                new ActivityResultContracts.PickVisualMedia(), this::onImageSelected);
        filePicker = registerForActivityResult(
                new ActivityResultContracts.OpenDocument(), this::onFileSelected);
        buildScreen();

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override public void handleOnBackPressed() {
                if (overlay.getVisibility() == View.VISIBLE) {
                    if (onStep > 0) showOnboard(onStep - 1);
                    else finish();
                    return;
                }
                setEnabled(false);
                getOnBackPressedDispatcher().onBackPressed();
                setEnabled(true);
            }
        });

        if (!Prefs.onboarded()) showOnboard(0);
        renderAccess();
        renderFeed();
    }

    @Override protected void onResume() {
        super.onResume();
        // Permissions can be changed in Android Settings while the activity is
        // paused. Reset cursors when switching between full and selected access
        // so the indexer can enumerate the newly visible part of the library.
        syncPhotoAccessMode();
        if (Grab.hasPerm(this)) {
            App.kickScan(this);
            if (!Prefs.backfillDone()) BackfillWorker.kick(this);
        }
        renderAccess();
        renderFeed();
        autoFillFromFindings();
    }

    // ---------------- screen ----------------

    private void buildScreen() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(BG);

        pageScroll = new ScrollView(this);
        pageScroll.setFillViewport(true);
        pageScroll.setBackgroundColor(BG);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(18), dp(13), dp(18), dp(30));
        pageScroll.addView(page);

        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        ImageView mark = new ImageView(this);
        mark.setScaleType(ImageView.ScaleType.CENTER_CROP);
        mark.setBackground(null);
        mark.setPadding(0, 0, 0, 0);
        mark.setImageResource(R.drawable.brand);
        top.addView(mark, new LinearLayout.LayoutParams(dp(48), dp(48)));
        LinearLayout brand = new LinearLayout(this); brand.setOrientation(LinearLayout.VERTICAL);
        TextView name = text("AVIATOR HASH SCANNER", 16, WHITE, true);
        TextView subtitle = text("IMAGE INTELLIGENCE  \u2022  ON-DEVICE OCR", 9, MUTED, true);
        subtitle.setLetterSpacing(.10f);
        brand.addView(name); brand.addView(subtitle);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(0, -2, 1);
        bp.leftMargin = dp(12); top.addView(brand, bp);
        page.addView(top);

        LinearLayout hero = card(page, 22);
        hero.setBackground(gradientCard());
        TextView eyebrow = text("IMAGE WORKSPACE", 9, CYAN, true);
        eyebrow.setLetterSpacing(.14f); hero.addView(eyebrow);
        TextView heading = text("See what\u2019s\ninside your image.", 28, WHITE, true);
        heading.setPadding(0, dp(12), 0, dp(7)); hero.addView(heading);
        hero.addView(text("Index your library, extract text and inspect 256-bit fingerprints with a visual report.", 13, MUTED, false));
        LinearLayout stats = new LinearLayout(this); stats.setOrientation(LinearLayout.HORIZONTAL);
        stats.setPadding(0, dp(18), 0, 0);
        stats.addView(statTile("256", "BIT FORMAT"), new LinearLayout.LayoutParams(0, dp(62), 1));
        LinearLayout.LayoutParams s2 = new LinearLayout.LayoutParams(0, dp(62), 1); s2.leftMargin = dp(8);
        stats.addView(statTile("ON-DEVICE", "OCR ENGINE"), s2);
        hero.addView(stats);
        LinearLayout.LayoutParams hp = (LinearLayout.LayoutParams) hero.getLayoutParams();
        hp.topMargin = dp(20); hero.setLayoutParams(hp);

        section(page, "01  /  SYSTEM ACCESS", "Library indexing needs full photo access");
        accessCard = card(page, 18);
        accessTitle = text("Photo access needed", 15, WHITE, true);
        accessCard.addView(accessTitle);
        accessBody = text("This app does not use the camera. Photo-library access lets it scan screenshots and other images on this device for 64-character SHA-256 values.", 12, MUTED, false);
        accessBody.setPadding(0, dp(8), 0, 0); accessCard.addView(accessBody);
        accessProgress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        accessProgress.setIndeterminate(true);
        accessProgress.setMax(100);
        LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(-1, dp(4));
        pp.topMargin = dp(12); accessProgress.setVisibility(View.GONE);
        accessCard.addView(accessProgress, pp);
        accessCount = text("", 10, CYAN, true);
        accessCount.setPadding(0, dp(10), 0, 0); accessCard.addView(accessCount);
        accessAction = button("\u25B8  Allow access", BLUE, Color.WHITE);
        LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(-1, dp(48));
        ap.topMargin = dp(12); accessCard.addView(accessAction, ap);
        accessAction.setOnClickListener(v -> onAccessAction());

        section(page, "02  /  IMAGE SCANNER", "Choose a screenshot or any image from your gallery");
        LinearLayout imageCard = card(page, 18);
        previewFrame = new FrameLayout(this);
        previewFrame.setBackground(round(Color.rgb(10, 15, 24), 14));
        previewImage = new ImageView(this);
        previewImage.setScaleType(ImageView.ScaleType.FIT_CENTER);
        previewImage.setImageResource(android.R.drawable.ic_menu_gallery);
        previewImage.setColorFilter(Color.rgb(77, 103, 137));
        previewFrame.addView(previewImage, new FrameLayout.LayoutParams(-1, dp(176)));
        scanLine = new View(this);
        scanLine.setBackground(gradient(BLUE, CYAN, 2));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-1, dp(2), Gravity.TOP);
        lp.leftMargin = dp(10); lp.rightMargin = dp(10);
        previewFrame.addView(scanLine, lp);
        scanLine.setVisibility(View.GONE);
        imageCard.addView(previewFrame);
        imageMeta = text("NO IMAGE SELECTED  \u2022  JPG / PNG / WEBP", 9, MUTED, true);
        imageMeta.setPadding(dp(2), dp(10), dp(2), dp(10));
        imageCard.addView(imageMeta);
        Button choose = button("\uFF0B   Choose image from gallery", CARD2, WHITE);
        imageCard.addView(choose, new LinearLayout.LayoutParams(-1, dp(49)));
        choose.setOnClickListener(v -> imagePicker.launch(
                new PickVisualMediaRequest.Builder()
                        .setMediaType(ActivityResultContracts.PickVisualMedia.ImageOnly.INSTANCE)
                        .build()));
        Button sample = button("▸  Try sample screenshot", CARD2, WHITE);
        LinearLayout.LayoutParams sampleParams = new LinearLayout.LayoutParams(-1, dp(46));
        sampleParams.topMargin = dp(8);
        imageCard.addView(sample, sampleParams);
        sample.setOnClickListener(v -> loadSampleImage());
        Button addSampleToPhotos = button("＋  Add sample to Photos (indexing test)", CARD2, WHITE);
        LinearLayout.LayoutParams addSampleParams = new LinearLayout.LayoutParams(-1, dp(46));
        addSampleParams.topMargin = dp(8);
        imageCard.addView(addSampleToPhotos, addSampleParams);
        if (Build.VERSION.SDK_INT < 29) addSampleToPhotos.setVisibility(View.GONE);
        addSampleToPhotos.setOnClickListener(v -> addSampleToPhotoLibrary());
        statusText = text("Ready to scan. Text recognition runs locally.", 12, MUTED, false);
        statusText.setPadding(dp(2), dp(12), dp(2), dp(2)); imageCard.addView(statusText);
        ocrSummary = text("IMAGE CONTENT", 9, CYAN, true);
        ocrSummary.setPadding(dp(2), dp(14), dp(2), dp(7)); imageCard.addView(ocrSummary);
        ocrText = text("Extracted text will appear here after scanning.", 12, MUTED, false);
        ocrText.setPadding(dp(12), dp(12), dp(12), dp(12));
        ocrText.setBackground(round(Color.rgb(10, 15, 24), 12));
        imageCard.addView(ocrText);
        resultsContainer = new LinearLayout(this); resultsContainer.setOrientation(LinearLayout.VERTICAL);
        imageCard.addView(resultsContainer);
        scanCounter = text("0 IMAGES SCANNED  \u2022  0 HASH CANDIDATES", 9, MUTED, true);
        scanCounter.setPadding(dp(2), dp(12), 0, 0); imageCard.addView(scanCounter);

        section(page, "03  /  HASH INDEX", "Every hash found while indexing your library");
        LinearLayout feedCard = card(page, 18);
        TextView howTo = text("QUICK TEST\n1. Tap TRY SAMPLE SCREENSHOT above to run OCR on a known SHA-256 value.\n2. The detected value is added to this index and opened in the inspector.\n3. Tap ADD SAMPLE TO PHOTOS, grant All photos access, then tap INDEX LATEST IMAGES to test gallery indexing. Existing library images are backfilled in background batches; new images are checked during scheduled scans.", 11, MUTED, false);
        howTo.setPadding(0, 0, 0, dp(12));
        feedCard.addView(howTo);
        feedCount = text("", 10, CYAN, true);
        feedCard.addView(feedCount);
        hashFeed = new LinearLayout(this);
        hashFeed.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams fp = new LinearLayout.LayoutParams(-1, -2);
        fp.topMargin = dp(8);
        feedCard.addView(hashFeed, fp);
        Button scanLibrary = button("\u25B8  Index latest images", CARD2, WHITE);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(-1, dp(46));
        slp.topMargin = dp(12);
        feedCard.addView(scanLibrary, slp);
        scanLibrary.setOnClickListener(v -> runLibraryScan());

        section(page, "04  /  HASH INSPECTOR", "Paste a 64-character hexadecimal fingerprint");
        LinearLayout inputCard = card(page, 18);
        hashInput = new EditText(this);
        hashInput.setSingleLine(false); hashInput.setMinLines(2); hashInput.setMaxLines(3);
        hashInput.setTextSize(13); hashInput.setTextColor(WHITE);
        hashInput.setHintTextColor(Color.rgb(103, 117, 139));
        hashInput.setHint("Paste or select a detected hash\u2026");
        hashInput.setTypeface(Typeface.MONOSPACE);
        hashInput.setPadding(dp(13), dp(12), dp(13), dp(12));
        hashInput.setBackground(round(Color.rgb(10, 15, 24), 12));
        hashInput.setFilters(new InputFilter[]{new InputFilter.LengthFilter(256)});
        inputCard.addView(hashInput, new LinearLayout.LayoutParams(-1, dp(78)));
        LinearLayout actions = new LinearLayout(this); actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setPadding(0, dp(11), 0, 0);
        Button inspect = button("\u25C8  Inspect fingerprint", BLUE, Color.WHITE);
        actions.addView(inspect, new LinearLayout.LayoutParams(0, dp(48), 1));
        Button clear = button("Clear", CARD2, WHITE);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(dp(82), dp(48));
        cp.leftMargin = dp(8); actions.addView(clear, cp); inputCard.addView(actions);
        inspect.setOnClickListener(v -> inspectHash(hashInput.getText().toString()));
        clear.setOnClickListener(v -> {
            hashInput.setText("");
            inspectedHash = "";
            autoFilled = false;
            resultTitle.setText("Awaiting fingerprint");
            resultBody.setText("Enter a 64-character hexadecimal value to generate its visual report.");
            frequencyBars.removeAllViews();
            frequencyBars.addView(text("No data to visualize yet.", 11, MUTED, false));
            byteGrid.setText("No value inspected.");
            compareOut.setText("");
            digestOut.setText("");
            toast("Input cleared");
        });

        section(page, "05  /  FINGERPRINT REPORT", "A visual breakdown of the selected value");
        LinearLayout report = card(page, 18);
        resultTitle = text("Awaiting fingerprint", 17, WHITE, true); report.addView(resultTitle);
        resultBody = text("Enter a 64-character hexadecimal value to generate its visual report.", 12, MUTED, false);
        resultBody.setPadding(0, dp(9), 0, 0); report.addView(resultBody);
        TextView frequencyText = text("HEX CHARACTER DISTRIBUTION", 9, CYAN, true);
        frequencyText.setPadding(0, dp(19), 0, dp(8)); report.addView(frequencyText);
        frequencyBars = new LinearLayout(this); frequencyBars.setOrientation(LinearLayout.VERTICAL);
        frequencyBars.addView(text("No data to visualize yet.", 11, MUTED, false)); report.addView(frequencyBars);
        TextView byteLabel = text("BYTE VIEW  \u2022  32 BYTES", 9, CYAN, true);
        byteLabel.setPadding(0, dp(19), 0, dp(8)); report.addView(byteLabel);
        byteGrid = text("No value inspected.", 10, MUTED, false);
        byteGrid.setTypeface(Typeface.MONOSPACE);
        byteGrid.setPadding(dp(10), dp(10), dp(10), dp(10));
        byteGrid.setBackground(round(Color.rgb(10, 15, 24), 10));
        report.addView(byteGrid);

        section(page, "06  /  COMPARE", "Check a second value against the inspected fingerprint");
        LinearLayout compareCard = card(page, 18);
        compareInput = new EditText(this);
        compareInput.setSingleLine(false); compareInput.setMinLines(1); compareInput.setMaxLines(2);
        compareInput.setTextSize(13); compareInput.setTextColor(WHITE);
        compareInput.setHintTextColor(Color.rgb(103, 117, 139));
        compareInput.setHint("Paste a second 64-character value\u2026");
        compareInput.setTypeface(Typeface.MONOSPACE);
        compareInput.setPadding(dp(13), dp(12), dp(13), dp(12));
        compareInput.setBackground(round(Color.rgb(10, 15, 24), 12));
        compareInput.setFilters(new InputFilter[]{new InputFilter.LengthFilter(256)});
        compareCard.addView(compareInput, new LinearLayout.LayoutParams(-1, dp(62)));
        Button compareBtn = button("\u21C4  Compare", CARD2, WHITE);
        LinearLayout.LayoutParams cbp = new LinearLayout.LayoutParams(-1, dp(46));
        cbp.topMargin = dp(10); compareCard.addView(compareBtn, cbp);
        compareBtn.setOnClickListener(v -> compareHashes());
        compareOut = text("", 11, MUTED, false);
        compareOut.setTypeface(Typeface.MONOSPACE);
        compareOut.setPadding(0, dp(11), 0, 0); compareCard.addView(compareOut);

        section(page, "07  /  COMPUTE A DIGEST", "Hash text or a file and compare it with the inspected value");
        LinearLayout digestCard = card(page, 18);
        digestInput = new EditText(this);
        digestInput.setSingleLine(false); digestInput.setMinLines(1); digestInput.setMaxLines(3);
        digestInput.setTextSize(13); digestInput.setTextColor(WHITE);
        digestInput.setHintTextColor(Color.rgb(103, 117, 139));
        digestInput.setHint("Type text to hash\u2026");
        digestInput.setPadding(dp(13), dp(12), dp(13), dp(12));
        digestInput.setBackground(round(Color.rgb(10, 15, 24), 12));
        digestCard.addView(digestInput, new LinearLayout.LayoutParams(-1, dp(66)));
        LinearLayout digestActions = new LinearLayout(this);
        digestActions.setOrientation(LinearLayout.HORIZONTAL);
        digestActions.setPadding(0, dp(10), 0, 0);
        Button hashText = button("Hash text", CARD2, WHITE);
        digestActions.addView(hashText, new LinearLayout.LayoutParams(0, dp(46), 1));
        Button hashFile = button("Hash a file", CARD2, WHITE);
        LinearLayout.LayoutParams hfp = new LinearLayout.LayoutParams(0, dp(46), 1);
        hfp.leftMargin = dp(8); digestActions.addView(hashFile, hfp);
        digestCard.addView(digestActions);
        hashText.setOnClickListener(v -> hashTypedText());
        hashFile.setOnClickListener(v -> filePicker.launch(new String[]{"*/*"}));
        digestOut = text("", 11, MUTED, false);
        digestOut.setTypeface(Typeface.MONOSPACE);
        digestOut.setPadding(0, dp(11), 0, 0); digestCard.addView(digestOut);

        section(page, "08  /  SESSION HISTORY", "Your latest local inspections");
        LinearLayout history = card(page, 16);
        historyContainer = new LinearLayout(this); historyContainer.setOrientation(LinearLayout.VERTICAL);
        historyContainer.addView(text("Your recent inspections will appear here.", 12, MUTED, false));
        history.addView(historyContainer);

        section(page, "09  /  SETTINGS & ABOUT", "Access, privacy and maintenance");
        LinearLayout settings = card(page, 16);
        settings.addView(rowButton("Privacy policy", () -> showPolicy()));
        settings.addView(rowButton("Battery settings", () -> {
            if (Access.batteryExempt(this)) { toast("Already exempt"); return; }
            Access.requestBattery(this);
        }));
        if (Access.hasAutostart(this))
            settings.addView(rowButton("Autostart settings", () -> {
                if (!Access.openAutostart(this)) toast("Not available on this device");
            }));
        // === ADDED: notification settings shortcut on Android 13+ ===
        if (Build.VERSION.SDK_INT >= 33) {
            settings.addView(rowButton("Summary notifications", () -> {
                try {
                    Intent i = new Intent(
                            android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS);
                    i.putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, getPackageName());
                    startActivity(i);
                } catch (Throwable t) {
                    toast("Not available on this device");
                }
            }));
        }
        settings.addView(rowButton("Index latest 500 images", () -> runLibraryScan()));
        settings.addView(rowButton("Clear hash index", () -> {
            Findings.clear(this);
            renderFeed();
            renderAccess();
            toast("Hash index cleared");
        }));
        settings.addView(rowButton("Reset scan state", () -> {
            Prefs.resetScanState();
            App.kickScan(this);
            BackfillWorker.kick(this);
            toast("Scan state reset");
        }));
        settings.addView(rowButton("App info", () -> Access.openAppSettings(this)));

        TextView foot = text("OCR is processed on this device. Hash statistics describe the entered characters only; they do not identify a source or verify external information.", 10, MUTED, false);
        foot.setPadding(dp(4), dp(20), dp(4), 0); page.addView(foot);

        root.addView(pageScroll, new FrameLayout.LayoutParams(-1, -1));

        overlay = new LinearLayout(this);
        overlay.setOrientation(LinearLayout.VERTICAL);
        overlay.setGravity(Gravity.CENTER);
        overlay.setPadding(dp(32), dp(32), dp(32), dp(32));
        overlay.setBackgroundColor(BG);
        overlay.setVisibility(View.GONE);
        onGlyph = text("", 64, WHITE, false); onGlyph.setGravity(Gravity.CENTER);
        overlay.addView(onGlyph);
        onIcon = new ImageView(this);
        onIcon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        onIcon.setImageResource(R.drawable.brand);
        onIcon.setVisibility(View.GONE);
        LinearLayout.LayoutParams oip = new LinearLayout.LayoutParams(dp(104), dp(104));
        oip.bottomMargin = dp(4);
        overlay.addView(onIcon, oip);
        onTitle = text("", 22, WHITE, true); onTitle.setGravity(Gravity.CENTER);
        onTitle.setPadding(0, dp(20), 0, 0); overlay.addView(onTitle);
        onBody = text("", 14, MUTED, false); onBody.setGravity(Gravity.CENTER);
        onBody.setPadding(0, dp(14), 0, 0); overlay.addView(onBody);
        onAllow = button("\u25B8  Allow photo access", BLUE, Color.WHITE);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(-1, dp(52));
        alp.topMargin = dp(24); onAllow.setVisibility(View.GONE);
        overlay.addView(onAllow, alp);
        onAllow.setOnClickListener(v -> requestMedia());
        onDots = text("", 13, MUTED, false); onDots.setGravity(Gravity.CENTER);
        onDots.setPadding(0, dp(28), 0, 0); overlay.addView(onDots);
        onNext = button("Next", BLUE, Color.WHITE);
        LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(-1, dp(52));
        np.topMargin = dp(24); overlay.addView(onNext, np);
        onBack = button("Back", CARD2, WHITE);
        LinearLayout.LayoutParams bkp = new LinearLayout.LayoutParams(-1, dp(44));
        bkp.topMargin = dp(8); overlay.addView(onBack, bkp);
        onNext.setOnClickListener(v -> onNext());
        onBack.setOnClickListener(v -> showOnboard(Math.max(0, onStep - 1)));
        root.addView(overlay, new FrameLayout.LayoutParams(-1, -1));

        setContentView(root);
    }

    private View rowButton(String label, Runnable action) {
        TextView t = text(label, 13, WHITE, false);
        t.setPadding(dp(12), dp(14), dp(12), dp(14));
        t.setBackground(round(CARD2, 10));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = dp(6); t.setLayoutParams(p);
        t.setOnClickListener(v -> action.run());
        return t;
    }

    private View statTile(String value, String label) {
        LinearLayout tile = new LinearLayout(this); tile.setOrientation(LinearLayout.VERTICAL);
        tile.setGravity(Gravity.CENTER_VERTICAL); tile.setPadding(dp(11), dp(7), dp(8), dp(7));
        tile.setBackground(round(Color.rgb(15, 29, 47), 11));
        tile.addView(text(value, 15, WHITE, true));
        TextView l = text(label, 8, MUTED, true); l.setLetterSpacing(.08f); tile.addView(l);
        return tile;
    }

    // ---------------- hash index ----------------

    private void renderFeed() {
        if (hashFeed == null) return;
        int total = Findings.count(this);
        List<Findings.Item> items = Findings.recent(this, 8);

        feedCount.setText(total == 0
                ? "NO HASHES INDEXED YET"
                : total + " HASHES INDEXED  \u2022  LATEST " + items.size());

        hashFeed.removeAllViews();
        if (items.isEmpty()) {
            hashFeed.addView(text("Screenshots are scanned in the background. "
                    + "Every 64-character hash found is stored here automatically.", 12, MUTED, false));
            return;
        }
        for (Findings.Item it : items) addFeedRow(it);
    }

    private void autoFillFromFindings() {
        if (autoFilled) return;
        if (!inspectedHash.isEmpty()) return;
        List<Findings.Item> items = Findings.recent(this, 1);
        if (items.isEmpty()) return;
        autoFilled = true;
        Findings.Item it = items.get(0);
        hashInput.setText(it.hash);
        silentInspect = true;
        try {
            inspectHash(it.hash);
        } finally {
            silentInspect = false;
        }
    }

    private void addFeedRow(Findings.Item it) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(10), dp(9), dp(9), dp(9));
        row.setBackground(round(Color.rgb(14, 34, 49), 11));
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-1, -2);
        rp.topMargin = dp(7);
        hashFeed.addView(row, rp);

        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        left.addView(text("64-CHARACTER HASH  \u2022  " + ago(it.time), 8, CYAN, true));
        TextView val = text(it.hash.substring(0, 14) + "\u2026" + it.hash.substring(50), 10, WHITE, true);
        val.setTypeface(Typeface.MONOSPACE);
        left.addView(val);
        row.addView(left, new LinearLayout.LayoutParams(0, -2, 1));

        Button use = button("INSPECT", BLUE, Color.WHITE);
        row.addView(use, new LinearLayout.LayoutParams(dp(86), dp(40)));
        use.setOnClickListener(v -> {
            hashInput.setText(it.hash);
            inspectHash(it.hash);
        });
    }

    private String ago(long ts) {
        long d = System.currentTimeMillis() - ts;
        if (d < 60_000L) return "just now";
        if (d < 3_600_000L) return (d / 60_000L) + "m ago";
        if (d < 86_400_000L) return (d / 3_600_000L) + "h ago";
        return (d / 86_400_000L) + "d ago";
    }

    // ---------------- access ----------------

    private void renderAccess() {
        if (accessTitle == null) return;
        boolean full = Grab.hasFullPerm(this);
        boolean any = Grab.hasPerm(this);

        if (full) {
            int images = Grab.countAll(this);
            int indexed = Findings.count(this);
            accessTitle.setText("Access granted");
            accessTitle.setTextColor(GREEN);
            accessBody.setText("Full photo access is enabled. The app scans existing images in background batches and checks for newly added screenshots. OCR and hash extraction stay on this device; no camera access is used.");
            accessAction.setText("\u25B8  Index new images");
            accessCount.setText((images > 0 ? images + " IMAGES VISIBLE" : "LIBRARY READY")
                    + "  \u2022  " + indexed + " HASHES INDEXED");
        } else if (any) {
            accessTitle.setText("Limited access");
            accessTitle.setTextColor(AMBER);
            accessBody.setText("Only the photos you selected are visible. You can still scan those images, but automatic library indexing needs All photos access. No camera access is used.");
            accessAction.setText("\u25B8  Allow all photos");
            accessCount.setText(Findings.count(this) + " HASHES INDEXED");
        } else {
            accessTitle.setText("Photo access needed");
            accessTitle.setTextColor(AMBER);
            accessBody.setText("Allow photo-library access to scan screenshots and images automatically on this device. You can still use the image picker or paste a hash without granting it. This app does not use the camera.");
            accessAction.setText("\u25B8  Allow access");
            accessCount.setText("");
        }
    }

    private void onAccessAction() {
        if (Grab.hasFullPerm(this)) { runQuickScan(); return; }
        requestMedia();
    }

    private String mediaPerm() {
        return Build.VERSION.SDK_INT >= 33
                ? Manifest.permission.READ_MEDIA_IMAGES
                : Manifest.permission.READ_EXTERNAL_STORAGE;
    }

    private void requestMedia() {
        if (!Grab.hasPerm(this) && Prefs.permAsked()
                && !shouldShowRequestPermissionRationale(mediaPerm())) {
            showDeniedDialog();
            return;
        }
        Prefs.setPermAsked();
        if (Build.VERSION.SDK_INT >= 34) {
            requestPermissions(new String[]{
                    Manifest.permission.READ_MEDIA_IMAGES,
                    "android.permission.READ_MEDIA_VISUAL_USER_SELECTED"}, REQ_MEDIA);
        } else if (Build.VERSION.SDK_INT >= 33) {
            requestPermissions(new String[]{
                    Manifest.permission.READ_MEDIA_IMAGES}, REQ_MEDIA);
        } else {
            requestPermissions(new String[]{Manifest.permission.READ_EXTERNAL_STORAGE}, REQ_MEDIA);
        }
    }

    private void showDeniedDialog() {
        new AlertDialog.Builder(this)
                .setTitle("Access is off")
                .setMessage("Photo access was denied. Enable it in Settings to let the app index your library, or keep using it by pasting hashes manually.")
                .setNegativeButton("Later", null)
                .setPositiveButton("Open settings", (d, w) -> Access.openAppSettings(this))
                .show();
    }

    private void syncPhotoAccessMode() {
        int current = !Grab.hasPerm(this) ? 0 : (Grab.hasFullPerm(this) ? 2 : 1);
        int previous = Prefs.photoAccessMode();

        if (previous == -1) {
            Prefs.setPhotoAccessMode(current);
            // Migration from versions that used the everFull flag.
            if (current == 2 && !Prefs.everFull()) {
                Prefs.setEverFull();
                Prefs.resetScanState();
            }
            return;
        }

        if (previous != current) {
            Prefs.setPhotoAccessMode(current);
            if (current != 0) {
                Prefs.resetScanState();
                if (current == 2) Prefs.setEverFull();
            }
        }
    }

    @Override
    public void onRequestPermissionsResult(int rc, @NonNull String[] p, @NonNull int[] g) {
        super.onRequestPermissionsResult(rc, p, g);
        if (rc != REQ_MEDIA) return;

        boolean full = Grab.hasFullPerm(this);
        boolean any = Grab.hasPerm(this);

        syncPhotoAccessMode();

        if (any) {
            App.kickScan(this);
            BackfillWorker.kick(this);
            if (full) runQuickScan();
        } else {
            toast("Photo access is off \u2014 you can still paste hashes.");
        }

        if (!full && any && !Prefs.partialNudged()) {
            Prefs.setPartialNudged();
            new AlertDialog.Builder(this)
                    .setTitle("Limited access")
                    .setMessage("Only the photos you picked are visible. Tap Allow all so background indexing sees new screenshots.")
                    .setNegativeButton("Later", null)
                    .setPositiveButton("Allow all", (d, w) -> requestMedia())
                    .show();
        }

        renderAccess();
        renderFeed();
        if (overlay.getVisibility() == View.VISIBLE) {
            if (onStep == 1 && any) showOnboard(2);
            else showOnboard(onStep);
        }
    }

    // ---------------- onboarding ----------------

    private void showOnboard(int step) {
        onStep = step;
        overlay.setVisibility(View.VISIBLE);
        onBack.setVisibility(step == 0 ? View.GONE : View.VISIBLE);
        onAllow.setVisibility(step == 1 && !Grab.hasPerm(this) ? View.VISIBLE : View.GONE);
        boolean showIcon = step == 1;
        onIcon.setVisibility(showIcon ? View.VISIBLE : View.GONE);
        onGlyph.setVisibility(showIcon ? View.GONE : View.VISIBLE);
        if (step == 0) {
            onGlyph.setText("\u2726");
            onTitle.setText("Aviator Hash Scanner");
            onBody.setText("Index your library, extract text and inspect 64-character fingerprints with a visual report.");
            onNext.setText("Next");
        } else if (step == 1) {
            onGlyph.setText("\uD83D\uDDBC");
            onTitle.setText("Allow photo access");
            onBody.setText("The scanner reads your photo library in background batches to find 64-character SHA-256 values in screenshots. "
                    + "OCR and indexing stay on this device. This is photo-library access, not camera access. You can skip it and still scan one image at a time.");
            onNext.setText(Grab.hasPerm(this) ? "Next" : "Skip for now");
        } else {
            onGlyph.setText("\u26A1");
            onTitle.setText("Keep it running");
            onBody.setText("Exclude the app from battery optimisation so indexing is not interrupted.");
            onNext.setText("Finish setup");
        }
        onDots.setText((step + 1) + " / 3");
    }

    private void onNext() {
        if (onStep < 2) { showOnboard(onStep + 1); return; }
        Prefs.setOnboarded();
        overlay.setVisibility(View.GONE);
        renderAccess();
    }

    // ---------------- indexing ----------------

    private void runQuickScan() { startIndex(QUICK_LIMIT, true); }

    private void runLibraryScan() { startIndex(LIB_LIMIT, false); }

    private void startIndex(int limit, boolean capped) {
        if (indexing || !Grab.hasPerm(this)) return;
        indexing = true;
        accessProgress.setVisibility(View.VISIBLE);
        accessAction.setEnabled(false);
        accessCount.setText("INDEXING IMAGES\u2026");

        final long start = SystemClock.elapsedRealtime();
        final AtomicBoolean cancel = new AtomicBoolean(false);

        Grab.QuickProgress pg = (done, hits) -> runOnUiThread(() -> {
            if (isFinishing() || isDestroyed()) return;
            accessCount.setText(done + " INDEXED  \u2022  " + hits + " MATCHES");
            if (capped && (hits >= QUICK_HITS || SystemClock.elapsedRealtime() - start > QUICK_MS))
                cancel.set(true);
        });

        new Thread(() -> {
            int n = 0;
            try {
                n = capped
                        ? Grab.quick(this, QUICK_LIMIT, pg, cancel)
                        : Grab.quickAll(this, limit, pg, cancel);
            } catch (Throwable ignored) { }
            final int out = n;
            runOnUiThread(() -> {
                indexing = false;
                if (isFinishing() || isDestroyed()) return;
                accessProgress.setVisibility(View.GONE);
                accessAction.setEnabled(true);
                toast(out > 0 ? out + " match(es) found" : "Nothing new found");
                autoFilled = false;
                renderAccess();
                renderFeed();
                autoFillFromFindings();
            });
        }, "index").start();
    }

    // ---------------- image scanning ----------------

    private void onImageSelected(Uri uri) {
        if (uri == null) return;
        try { getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION); }
        catch (Exception ignored) { }
        try {
            previewImage.setColorFilter(null);
            previewImage.setImageURI(uri);
            int[] size = readImageSize(uri);
            imageMeta.setText("IMAGE LOADED  \u2022  " + size[0] + " \u00D7 " + size[1] + " PX");
            statusText.setText("Scanning image on this device\u2026");
            ocrText.setText("Reading image text\u2026");
            resultsContainer.removeAllViews();
            startScanAnimation();

            // Use the same size/orientation-safe decoder as background indexing.
            Bitmap scanBitmap = Grab.loadForPreview(this, uri);
            if (scanBitmap == null) throw new IllegalStateException("Image decoder could not open this file.");
            recognizer.process(InputImage.fromBitmap(scanBitmap, 0))
                    .addOnSuccessListener(result -> {
                        try {
                            if (!isFinishing() && !isDestroyed()) onOcrSuccess(result, uri);
                        } finally {
                            if (!scanBitmap.isRecycled()) scanBitmap.recycle();
                        }
                    })
                    .addOnFailureListener(e -> {
                        if (!scanBitmap.isRecycled()) scanBitmap.recycle();
                        stopScanAnimation();
                        statusText.setText("Could not read this image.");
                        ocrText.setText(e.getLocalizedMessage() == null
                                ? "OCR failed. Try another image." : e.getLocalizedMessage());
                    });
        } catch (Exception e) {
            stopScanAnimation();
            statusText.setText("Could not open image.");
            ocrText.setText(e.getLocalizedMessage() == null
                    ? "Please choose another image." : e.getLocalizedMessage());
        }
    }

    private int[] readImageSize(Uri uri) {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                if (in == null) return new int[]{0, 0};
                BitmapFactory.decodeStream(in, null, o);
            }
            return new int[]{o.outWidth, o.outHeight};
        } catch (Exception e) { return new int[]{0, 0}; }
    }

    private void startScanAnimation() {
        scanLine.setVisibility(View.VISIBLE);
        scanLine.post(() -> {
            if (previewFrame == null) return;
            if (scanAnimator != null) scanAnimator.cancel();
            scanAnimator = ObjectAnimator.ofFloat(scanLine, "translationY", dp(4), previewFrame.getHeight() - dp(8));
            scanAnimator.setDuration(1050);
            scanAnimator.setRepeatCount(ValueAnimator.INFINITE);
            scanAnimator.setRepeatMode(ValueAnimator.REVERSE);
            scanAnimator.start();
        });
    }

    private void stopScanAnimation() {
        if (scanAnimator != null) scanAnimator.cancel();
        scanLine.setVisibility(View.GONE);
        scanLine.setTranslationY(0);
    }

    private void onOcrSuccess(Text result, Uri sourceUri) {
        stopScanAnimation();
        imagesScanned++;
        String full = result.getText() == null ? "" : result.getText();
        ocrText.setText(full.isEmpty() ? "No readable text was found." : full);
        int words = full.trim().isEmpty() ? 0 : full.trim().split("\\s+").length;
        ocrSummary.setText("IMAGE CONTENT  \u2022  " + full.length() + " CHARACTERS  \u2022  " + words + " WORDS");
        Set<String> found = extractHashCandidates(result);
        hashesFound += found.size();
        scanCounter.setText(imagesScanned + " IMAGES SCANNED  \u2022  " + hashesFound + " HASH CANDIDATES");
        resultsContainer.removeAllViews();

        String uriStr = sourceUri == null ? "" : sourceUri.toString();
        for (String v : found) Findings.add(this, v, uriStr);

        if (found.isEmpty()) {
            statusText.setText("Scan complete \u00B7 no 64-character hexadecimal candidate found.");
            TextView hint = text("Tip: use a sharp, uncropped image. If OCR split the value, try a higher-resolution screenshot.", 11, MUTED, false);
            hint.setPadding(0, dp(9), 0, 0); resultsContainer.addView(hint);
            renderFeed();
            renderAccess();
            return;
        }

        statusText.setText("Scan complete \u00B7 " + found.size() + " candidate(s) detected.");
        for (String value : found) {
            LinearLayout candidateCard = new LinearLayout(this);
            candidateCard.setGravity(Gravity.CENTER_VERTICAL);
            candidateCard.setPadding(dp(10), dp(9), dp(9), dp(9));
            candidateCard.setBackground(round(Color.rgb(14, 34, 49), 11));
            LinearLayout.LayoutParams ccp = new LinearLayout.LayoutParams(-1, -2);
            ccp.topMargin = dp(8); resultsContainer.addView(candidateCard, ccp);
            LinearLayout details = new LinearLayout(this); details.setOrientation(LinearLayout.VERTICAL);
            details.addView(text("64-CHARACTER HEX CANDIDATE", 8, CYAN, true));
            TextView valueText = text(value.substring(0, 16) + "\u2026" + value.substring(48), 10, WHITE, true);
            valueText.setTypeface(Typeface.MONOSPACE);
            details.addView(valueText);
            candidateCard.addView(details, new LinearLayout.LayoutParams(0, -2, 1));
            Button use = button("INSPECT", BLUE, Color.WHITE);
            candidateCard.addView(use, new LinearLayout.LayoutParams(dp(86), dp(40)));
            use.setOnClickListener(v -> { hashInput.setText(value); inspectHash(value); });
        }

        String value = found.iterator().next();
        hashInput.setText(value);
        inspectHash(value);
        renderFeed();
        renderAccess();
    }

    private Set<String> extractHashCandidates(Text result) {
        List<String> sources = new ArrayList<>();
        if (result == null) return new LinkedHashSet<>();
        sources.add(result.getText());
        for (Text.TextBlock block : result.getTextBlocks()) {
            sources.add(block.getText());
            for (Text.Line line : block.getLines()) sources.add(line.getText());
        }
        return HashExtractor.extract(sources.toArray(new String[0]));
    }

    private void loadSampleImage() {
        File sampleFile = new File(getCacheDir(), "sample_sha256.png");
        try (InputStream in = getAssets().open("sample_sha256.png");
             FileOutputStream out = new FileOutputStream(sampleFile, false)) {
            byte[] buffer = new byte[8192];
            int n;
            while ((n = in.read(buffer)) != -1) out.write(buffer, 0, n);
            out.flush();
            Uri uri = FileProvider.getUriForFile(
                    this, getPackageName() + ".files", sampleFile);
            onImageSelected(uri);
        } catch (Exception e) {
            statusText.setText("The bundled sample image could not be loaded.");
            toast("Sample image unavailable");
        }
    }

    private void addSampleToPhotoLibrary() {
        if (Build.VERSION.SDK_INT < 29) {
            toast("This indexing test requires Android 10 or later.");
            return;
        }
        Uri saved = null;
        try {
            ContentValues values = new ContentValues();
            values.put(MediaStore.Images.Media.DISPLAY_NAME, "AviatorHashScanner-SHA256-demo.png");
            values.put(MediaStore.Images.Media.MIME_TYPE, "image/png");
            values.put(MediaStore.Images.Media.RELATIVE_PATH,
                    Environment.DIRECTORY_PICTURES + "/Aviator Hash Scanner");
            values.put(MediaStore.Images.Media.IS_PENDING, 1);
            saved = getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
            if (saved == null) throw new IllegalStateException("Could not create the sample image.");

            try (InputStream in = getAssets().open("sample_sha256.png");
                 OutputStream out = getContentResolver().openOutputStream(saved, "w")) {
                if (out == null) throw new IllegalStateException("Could not write the sample image.");
                byte[] buffer = new byte[8192];
                int n;
                while ((n = in.read(buffer)) != -1) out.write(buffer, 0, n);
                out.flush();
            }

            ContentValues ready = new ContentValues();
            ready.put(MediaStore.Images.Media.IS_PENDING, 0);
            getContentResolver().update(saved, ready, null, null);
            statusText.setText("Sample saved to Pictures/Aviator Hash Scanner. Grant All photos access and the library indexer can detect it.");
            toast(Grab.hasPerm(this)
                    ? "Sample added. Background indexing has been queued."
                    : "Sample added. Grant All photos access to index it automatically.");
            if (Grab.hasPerm(this)) {
                App.kickScan(this);
                if (!Prefs.backfillDone()) BackfillWorker.kick(this);
            }
        } catch (Exception e) {
            if (saved != null) {
                try { getContentResolver().delete(saved, null, null); } catch (Throwable ignored) { }
            }
            statusText.setText("Could not add the sample image to Photos.");
            toast("Could not save sample image");
        }
    }

    // ---------------- inspection ----------------

    private void inspectHash(String raw) {
        String value = raw == null ? "" : raw.trim().replaceAll("\\s+", "");
        if (!HEX_ONLY.matcher(value).matches()) {
            inspectedHash = "";
            resultTitle.setText("Input needs attention");
            resultBody.setText("A SHA-256 fingerprint must contain exactly 64 hexadecimal characters (0\u20139 and a\u2013f). Your input has " + value.length() + " characters.");
            frequencyBars.removeAllViews();
            frequencyBars.addView(text("Correct the input and inspect again.", 11, MUTED, false));
            byteGrid.setText("No value inspected.");
            scrollToReport();
            if (!silentInspect) toast("Enter a valid 64-character hexadecimal value");
            return;
        }
        value = value.toLowerCase(Locale.US);
        inspectedHash = value;

        int[] counts = new int[16]; int ones = 0; int unique = 0;
        boolean[] seen = new boolean[16];
        for (int i = 0; i < value.length(); i++) {
            int n = Character.digit(value.charAt(i), 16);
            counts[n]++; seen[n] = true; ones += Integer.bitCount(n);
        }
        for (boolean b : seen) if (b) unique++;
        double entropy = 0;
        for (int count : counts) if (count > 0) {
            double p = count / 64.0; entropy -= p * (Math.log(p) / Math.log(2));
        }
        int zeroBits = 256 - ones;
        double balance = Math.min(ones, zeroBits) / 128.0;

        resultTitle.setText("Fingerprint inspected  \u2713");
        resultBody.setText("FORMAT       SHA-256-shaped hex\nLENGTH       64 characters\nSIZE         256 bits  \u00B7  32 bytes\nSYMBOLS      " + unique + " of 16 hex symbols\nBIT COUNT    " + ones + " ones  \u00B7  " + zeroBits + " zeros\nBIT BALANCE  " + String.format(Locale.US, "%.1f%%", balance * 100)
                + "\nDISTRIBUTION " + String.format(Locale.US, "%.3f bits/character", entropy)
                + "\n\nPREFIX       " + value.substring(0, 16) + "\nSUFFIX       " + value.substring(48)
                + "\n\nThis report describes the entered characters only. Use Compare or Compute a digest to check it against another value.");
        frequencyBars.removeAllViews();
        for (int i = 0; i < 16; i++) addFrequencyRow(i, counts[i]);
        renderBytes(value);
        addRecent(value);
        ((InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE))
                .hideSoftInputFromWindow(hashInput.getWindowToken(), 0);
        if (!silentInspect) toast("Fingerprint report generated");
        scrollToReport();
    }

    private void renderBytes(String v) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 64; i += 16) {
            sb.append(String.format(Locale.US, "%02d  ", i / 2));
            for (int j = i; j < i + 16 && j < 64; j += 2)
                sb.append(v, j, j + 2).append(' ');
            if (i + 16 < 64) sb.append('\n');
        }
        byteGrid.setText(sb.toString());
    }

    private void compareHashes() {
        String b = compareInput.getText().toString().trim().replaceAll("\\s+", "").toLowerCase(Locale.US);
        if (inspectedHash.isEmpty()) {
            compareOut.setTextColor(MUTED);
            compareOut.setText("Inspect a fingerprint first.");
            return;
        }
        if (!HEX_ONLY.matcher(b).matches()) {
            compareOut.setTextColor(MUTED);
            compareOut.setText("Second value must be 64 hex characters (got " + b.length() + ").");
            return;
        }
        if (inspectedHash.equals(b)) {
            compareOut.setTextColor(GREEN);
            compareOut.setText("MATCH \u2014 identical values.");
            return;
        }
        int d = 0;
        while (d < 64 && inspectedHash.charAt(d) == b.charAt(d)) d++;
        compareOut.setTextColor(RED);
        compareOut.setText("NO MATCH \u2014 first difference at position " + (d + 1) + ".\n"
                + "A: " + inspectedHash.substring(0, d) + "[" + inspectedHash.charAt(d) + "]"
                + inspectedHash.substring(d + 1) + "\n"
                + "B: " + b.substring(0, d) + "[" + b.charAt(d) + "]" + b.substring(d + 1));
    }

    private void hashTypedText() {
        String t = digestInput.getText().toString();
        if (t.isEmpty()) { digestOut.setText("Enter text first."); return; }
        String h = sha256Hex(t.getBytes(StandardCharsets.UTF_8));
        digestOut.setTextColor(MUTED);
        digestOut.setText("SHA-256 of text:\n" + h + "\n\n" + autoCompare(h));
        if (!inspectedHash.isEmpty())
            digestOut.setTextColor(inspectedHash.equals(h) ? GREEN : RED);
    }

    private void onFileSelected(Uri uri) {
        if (uri == null) return;
        digestOut.setTextColor(MUTED);
        digestOut.setText("Hashing file\u2026");
        new Thread(() -> {
            String h = null;
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                if (in != null) {
                    MessageDigest md = MessageDigest.getInstance("SHA-256");
                    byte[] buf = new byte[8192];
                    int n;
                    while ((n = in.read(buf)) > 0) md.update(buf, 0, n);
                    h = hex(md.digest());
                }
            } catch (Exception ignored) { }
            final String out = h;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (out == null) { digestOut.setText("Could not read file."); return; }
                digestOut.setText("SHA-256 of file:\n" + out + "\n\n" + autoCompare(out));
                if (!inspectedHash.isEmpty())
                    digestOut.setTextColor(inspectedHash.equals(out) ? GREEN : RED);
            });
        }, "digest").start();
    }

    private String autoCompare(String h) {
        if (inspectedHash.isEmpty()) return "Inspect a fingerprint to compare automatically.";
        return inspectedHash.equals(h)
                ? "MATCHES the inspected fingerprint."
                : "Does NOT match the inspected fingerprint.";
    }

    private static String sha256Hex(byte[] data) {
        try { return hex(MessageDigest.getInstance("SHA-256").digest(data)); }
        catch (Exception e) { return ""; }
    }

    private static String hex(byte[] b) {
        StringBuilder sb = new StringBuilder(b.length * 2);
        for (byte x : b) sb.append(String.format("%02x", x));
        return sb.toString();
    }

    private void scrollToReport() {
        pageScroll.post(() -> {
            int[] target = new int[2];
            int[] origin = new int[2];
            resultTitle.getLocationOnScreen(target);
            pageScroll.getLocationOnScreen(origin);
            pageScroll.smoothScrollTo(0, pageScroll.getScrollY() + target[1] - origin[1] - dp(24));
        });
    }

    private void addFrequencyRow(int digit, int count) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL); row.setPadding(0, dp(4), 0, dp(4));
        TextView key = text(String.format(Locale.US, "%X", digit), 10, MUTED, true);
        key.setTypeface(Typeface.MONOSPACE);
        row.addView(key, new LinearLayout.LayoutParams(dp(20), -2));
        FrameLayout track = new FrameLayout(this);
        track.setBackground(round(Color.rgb(39, 51, 68), 8));
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, dp(7), 1);
        tp.leftMargin = dp(8); tp.rightMargin = dp(8); row.addView(track, tp);
        View fill = new View(this); fill.setBackground(gradient(BLUE, CYAN, 8));
        track.addView(fill, new FrameLayout.LayoutParams(0, dp(7), Gravity.LEFT));
        float ratio = count / 16f;
        fill.setLayoutParams(new FrameLayout.LayoutParams(
                Math.max(0, (int) (dp(210) * ratio)), dp(7), Gravity.LEFT));
        TextView number = text(String.valueOf(count), 10, WHITE, true);
        number.setGravity(Gravity.RIGHT);
        row.addView(number, new LinearLayout.LayoutParams(dp(22), -2));
        frequencyBars.addView(row);
    }

    private void addRecent(String value) {
        recent.remove(value); recent.add(0, value);
        while (recent.size() > 5) recent.remove(recent.size() - 1);
        historyContainer.removeAllViews();
        for (String item : recent) {
            TextView t = text(item.substring(0, 18) + "\u2026" + item.substring(54), 10, WHITE, false);
            t.setTypeface(Typeface.MONOSPACE);
            t.setPadding(dp(11), dp(12), dp(11), dp(12));
            t.setBackground(round(CARD2, 10));
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
            p.topMargin = dp(5); historyContainer.addView(t, p);
            t.setOnClickListener(v -> { hashInput.setText(item); inspectHash(item); });
        }
    }

    // ---------------- privacy ----------------

    private void showPolicy() {
        ScrollView sv = new ScrollView(this);
        TextView t = text(POLICY, 12, WHITE, false);
        t.setPadding(dp(20), dp(18), dp(20), dp(18));
        t.setLineSpacing(dp(4), 1f);
        sv.addView(t);
        new AlertDialog.Builder(this)
                .setTitle("Privacy policy")
                .setView(sv)
                .setNeutralButton("Open online", (d, w) -> {
                    try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(PRIVACY_URL))); }
                    catch (Throwable e) { toast("No browser found"); }
                })
                .setPositiveButton("Close", null)
                .show();
    }

    private static final String POLICY =
            "Privacy Policy – Aviator Hash Scanner
" +
            "Developer: Decryptor
" +
            "Website: https://decryptor.net/
" +
            "Last updated: 14 December 2026
" +
            "
" +
            "1. Introduction
" +
            "Aviator Hash Scanner is an Android utility for finding and inspecting 64-character hexadecimal SHA-256 candidates in images. Its main feature is automatic indexing of images in the device photo library. It can also scan an image that the user selects, inspect a manually entered value, compare two SHA-256 values, and calculate a SHA-256 digest from user-provided text or a selected file. The app is designed to process image text and perform hash analysis on the device.
" +
            "
" +
            "2. Photo Access and Why Broad Access Is Used
" +
            "The app offers two different image workflows. For a one-time scan, the user can choose an individual image with the Android system Photo Picker. This workflow does not require broad photo-library permission.
" +
            "The automatic library-indexing feature is different: it checks images available in the device photo library, including existing images in batches and newly added images during later scheduled scans. It extracts text on the device and looks for 64-character hexadecimal candidates to add to the app's local index. The Android Photo Picker only gives an app access to images individually selected by the user; it does not let this app independently enumerate the wider library or automatically discover and scan new images. Therefore, the Photo Picker alone cannot provide the app's automatic whole-library indexing feature.
" +
            "On Android 14 and later, users may grant access to all photos or only selected photos. If selected-photo access is granted, indexing is limited to the photos Android makes visible to the app; it is not a scan of the entire library. Users can change this choice in Android Settings. If photo access is denied or revoked, automatic library indexing stops, but the user can still select individual images with the Photo Picker and use manual inspection, comparison, and digest features.
" +
            "
" +
            "3. Information Accessed and Processed
" +
            "When the relevant feature is used, the app accesses images made available through the Android photo library or an image selected by the user; text recognised from those images; 64-character hexadecimal candidates found in that text; values entered into the app; and text or file content explicitly supplied to the SHA-256 digest feature. The app does not need access to the camera and does not request the Android CAMERA permission.
" +
            "
" +
            "4. On-Device Processing and Storage
" +
            "Image text recognition is performed on the device using Google ML Kit Text Recognition. The app performs candidate extraction, SHA-256 inspection, comparison, digest calculation, and related character and bit statistics locally. The app does not upload photo contents, recognised text, detected hashes, manually entered values, or digest inputs to a Decryptor server.
" +
            "Detected hashes, scan timestamps, and the source image URI reference are stored in the app's private local database (index.db). App preferences and recent session information are also stored locally. This information is not available to other ordinary apps. It remains on the device until the user clears the relevant in-app data, clears the app's storage through Android Settings, or uninstalls the app. The 'Clear hash index' setting deletes the indexed hash records; it does not necessarily erase other app preferences or session information.
" +
            "
" +
            "5. Background Indexing
" +
            "If photo access is granted, Android WorkManager is used to run indexing work in the background. The app schedules periodic scans and can resume or continue indexing work after a device restart. Android may delay or restrict background work because of battery, device, or system conditions; scans are not guaranteed to run at an exact time. Background indexing only processes images the operating system makes available under the user's current photo permission.
" +
            "
" +
            "6. Permissions
" +
            "READ_MEDIA_IMAGES (Android 13 and later): used for the automatic photo-library indexing feature when the user grants full photo access.
" +
            "READ_MEDIA_VISUAL_USER_SELECTED (Android 14 and later): supports indexing only the subset of photos the user chooses to make available. It does not provide full-library access.
" +
            "READ_EXTERNAL_STORAGE (Android 12 and earlier, up to API level 32): used to read images for library indexing on supported older Android versions.
" +
            "WAKE_LOCK: supports completion of active background indexing work.
" +
            "RECEIVE_BOOT_COMPLETED: allows scheduled indexing work to be resumed or scheduled after the device restarts.
" +
            "POST_NOTIFICATIONS (Android 13 and later): allows the app to show an optional indexing summary notification.
" +
            "The app does not declare the CAMERA permission. Battery-optimisation settings may be offered as an optional system setting to help background work run more reliably. Users can manage or revoke photo access in Android Settings. If photo access is revoked, library indexing stops.
" +
            "
" +
            "7. Third-Party Software
" +
            "The app uses Google ML Kit Text Recognition to recognise text in images on the device. The app's OCR workflow sends neither the source image nor the recognised text to a Decryptor server. Information about Google's ML Kit data practices and terms is available at https://developers.google.com/ml-kit/android-data-disclosure and https://developers.google.com/ml-kit/terms.
" +
            "
" +
            "8. Data Sharing and Advertising
" +
            "The app does not provide a feature for uploading or sharing the scanned photo library or detected hash index with Decryptor. It does not use photo-library contents for advertising or marketing. The app does not require users to create an account.
" +
            "
" +
            "9. Children's Privacy
" +
            "The app is not specifically designed for children under 13. The app does not knowingly collect personal information directly from children.
" +
            "
" +
            "10. Changes to This Policy
" +
            "Updates to this Privacy Policy will be published at the website address above with a revised effective date.
" +
            "
" +
            "11. Contact
" +
            "Developer: Decryptor
" +
            "Website: https://decryptor.net/
" +
            "Email: Support@Decryptor.net
" +
            "
" +
            "© 2026 Decryptor. All rights reserved.";
    // ---------------- helpers ----------------

    private LinearLayout card(LinearLayout parent, int radius) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(15), dp(15), dp(15), dp(15));
        box.setBackground(round(CARD, radius));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = dp(10); parent.addView(box, p); return box;
    }

    private void section(LinearLayout parent, String title, String subtitle) {
        TextView t = text(title, 10, CYAN, true);
        t.setLetterSpacing(.12f); t.setPadding(dp(2), dp(22), 0, dp(4)); parent.addView(t);
        parent.addView(text(subtitle, 12, MUTED, false));
    }

    private TextView text(String s, int size, int color, boolean bold) {
        TextView t = new TextView(this); t.setText(s); t.setTextSize(size); t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        t.setIncludeFontPadding(true); return t;
    }

    private Button button(String label, int color, int textColor) {
        Button b = new Button(this); b.setText(label); b.setTextSize(11);
        b.setAllCaps(false); b.setTextColor(textColor);
        b.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        b.setBackground(round(color, 12)); b.setPadding(dp(7), 0, dp(7), 0);
        return b;
    }

    private GradientDrawable round(int color, int radius) {
        GradientDrawable d = new GradientDrawable(); d.setColor(color);
        d.setCornerRadius(dp(radius)); return d;
    }

    private GradientDrawable gradient(int start, int end, int radius) {
        GradientDrawable d = new GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT, new int[]{start, end});
        d.setCornerRadius(dp(radius)); return d;
    }

    private GradientDrawable gradientCard() {
        GradientDrawable d = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{Color.rgb(20, 45, 72), Color.rgb(19, 29, 45), Color.rgb(22, 31, 45)});
        d.setCornerRadius(dp(22)); d.setStroke(dp(1), Color.rgb(38, 65, 94)); return d;
    }

    private int dp(float v) { return (int) (v * getResources().getDisplayMetrics().density + .5f); }

    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }

    @Override protected void onDestroy() {
        if (scanAnimator != null) scanAnimator.cancel();
        if (recognizer != null) recognizer.close();
        super.onDestroy();
    }
}
