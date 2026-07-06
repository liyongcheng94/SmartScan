package com.willli.smart_scan;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;
import android.os.Vibrator;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.journeyapps.barcodescanner.BarcodeCallback;
import com.journeyapps.barcodescanner.BarcodeResult;
import com.journeyapps.barcodescanner.DecoratedBarcodeView;
import com.journeyapps.barcodescanner.DefaultDecoderFactory;
import com.google.zxing.ResultPoint;
import com.google.zxing.BarcodeFormat;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class BatchScanActivity extends AppCompatActivity {
  private static final int CAMERA_PERMISSION_REQUEST = 100;
  private static final long DUPLICATE_TOAST_DEBOUNCE_MS = 2500;

  private DecoratedBarcodeView barcodeView;
  private ScanDatabase database;
  private List<ScanResult> scanResults;
  private BatchScanAdapter adapter;
  private RecyclerView recyclerView;
  private TextView countTextView;
  private Button finishButton;
  private Button exportButton;
  private String currentBatchId;
  private boolean isScanning = false;

  // 按二维码内容分桶的去抖时间戳，避免相机持续对着同一码时 Toast 刷屏
  private final Map<String, Long> lastDuplicateShownAtMs = new HashMap<>();
  private ToneGenerator toneGen;
  private Vibrator vibrator;
  // 单线程后台执行器：DB 写入和提示音共用，避免每次 new Thread() 和 ToneGenerator 并发
  private final ExecutorService bgExecutor = Executors.newSingleThreadExecutor();

  @Override
  protected void onCreate(Bundle savedInstanceState) {
    super.onCreate(savedInstanceState);
    setContentView(R.layout.activity_batch_scan);

    try {
      database = ScanDatabase.getDatabase(this);
      currentBatchId = "batch_" + UUID.randomUUID().toString().substring(0, 8);

      initViews();
      setupRecyclerView();

      try {
        toneGen = new ToneGenerator(AudioManager.STREAM_NOTIFICATION, 80);
      } catch (RuntimeException e) {
        android.util.Log.w("BatchScanActivity", "ToneGenerator init failed", e);
        toneGen = null;
      }
      vibrator = (Vibrator) getSystemService(VIBRATOR_SERVICE);

      // 检查摄像头权限
      if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
        ActivityCompat.requestPermissions(this,
            new String[] { Manifest.permission.CAMERA }, CAMERA_PERMISSION_REQUEST);
      } else {
        startScanning();
      }
    } catch (Exception e) {
      Toast.makeText(this, "初始化失败: " + e.getMessage(), Toast.LENGTH_LONG).show();
      finish();
    }
  }

  private void initViews() {
    try {
      scanResults = new ArrayList<>();

      barcodeView = findViewById(R.id.barcode_scanner);
      recyclerView = findViewById(R.id.recycler_view);
      countTextView = findViewById(R.id.count_text);
      finishButton = findViewById(R.id.finish_button);
      exportButton = findViewById(R.id.export_button);

      if (barcodeView == null || recyclerView == null || countTextView == null ||
          finishButton == null || exportButton == null) {
        throw new RuntimeException("无法找到必要的界面元素");
      }

      finishButton.setOnClickListener(v -> {
        if (isScanning) {
          stopScanning();
        } else {
          startScanning();
        }
      });

      exportButton.setOnClickListener(v -> {
        if (scanResults.isEmpty()) {
          Toast.makeText(this, "没有扫描结果可导出", Toast.LENGTH_SHORT).show();
        } else {
          exportCurrentBatch();
        }
      });

      updateUI();
    } catch (Exception e) {
      Toast.makeText(this, "界面初始化失败: " + e.getMessage(), Toast.LENGTH_LONG).show();
      finish();
    }
  }

  private void setupRecyclerView() {
    adapter = new BatchScanAdapter(scanResults);
    recyclerView.setLayoutManager(new LinearLayoutManager(this));
    recyclerView.setAdapter(adapter);

    // 配置支持的条形码格式，包括二维码和一维条形码
    Collection<BarcodeFormat> formats = Arrays.asList(
        BarcodeFormat.QR_CODE,
        BarcodeFormat.DATA_MATRIX,
        BarcodeFormat.AZTEC,
        BarcodeFormat.PDF_417,
        BarcodeFormat.CODE_128,
        BarcodeFormat.CODE_39,
        BarcodeFormat.CODE_93,
        BarcodeFormat.CODABAR,
        BarcodeFormat.EAN_13,
        BarcodeFormat.EAN_8,
        BarcodeFormat.ITF,
        BarcodeFormat.UPC_A,
        BarcodeFormat.UPC_E,
        BarcodeFormat.RSS_14,
        BarcodeFormat.RSS_EXPANDED);
    barcodeView.getBarcodeView().setDecoderFactory(new DefaultDecoderFactory(formats));
  }

  private void startScanning() {
    try {
      isScanning = true;
      finishButton.setText("停止扫描");

      barcodeView.decodeContinuous(new BarcodeCallback() {
        @Override
        public void barcodeResult(BarcodeResult result) {
          try {
            if (result.getText() != null && !isDuplicate(result.getText())) {
              ScanResult scanResult = new ScanResult(
                  result.getText(),
                  result.getBarcodeFormat().toString(),
                  System.currentTimeMillis(),
                  currentBatchId);

              saveScanResult(scanResult);
              scanResults.add(0, scanResult);

              runOnUiThread(() -> {
                adapter.notifyItemInserted(0);
                recyclerView.scrollToPosition(0);
                updateUI();
              });
            }
          } catch (Exception e) {
            runOnUiThread(() -> Toast.makeText(BatchScanActivity.this,
                "处理扫描结果失败: " + e.getMessage(), Toast.LENGTH_SHORT).show());
          }
        }

        @Override
        public void possibleResultPoints(List<ResultPoint> resultPoints) {
        }
      });

      barcodeView.resume();
    } catch (Exception e) {
      Toast.makeText(this, "启动扫描失败: " + e.getMessage(), Toast.LENGTH_LONG).show();
      isScanning = false;
      finishButton.setText("开始扫描");
    }
  }

  private void stopScanning() {
    isScanning = false;
    finishButton.setText("开始扫描");
    barcodeView.pause();
  }

  /**
   * 判断是否为重复扫描。即使重复，同一内容在 DUPLICATE_TOAST_DEBOUNCE_MS 内
   * 只会弹一次 Toast + 提示音，避免相机持续对着同一二维码时 Toast 排队刷屏。
   */
  private boolean isDuplicate(String content) {
    for (ScanResult result : scanResults) {
      if (result.getContent().equals(content)) {
        long now = SystemClock.elapsedRealtime();
        Long last = lastDuplicateShownAtMs.get(content);
        if (last == null || (now - last) >= DUPLICATE_TOAST_DEBOUNCE_MS) {
          lastDuplicateShownAtMs.put(content, now);
          runOnUiThread(() ->
              Toast.makeText(this, "重复的二维码: " + content, Toast.LENGTH_SHORT).show());
          playDuplicateFeedback();
        }
        return true;
      }
    }
    return false;
  }

  private void playDuplicateFeedback() {
    final ToneGenerator g = toneGen;
    final Vibrator v = vibrator;
    if (g == null && v == null) return;
    bgExecutor.execute(() -> {
      if (g != null) {
        g.startTone(ToneGenerator.TONE_PROP_BEEP, 120);
        try { Thread.sleep(160); } catch (InterruptedException ignored) { }
        g.startTone(ToneGenerator.TONE_PROP_BEEP, 120);
      }
      if (v != null && v.hasVibrator()) {
        // 与双短音节拍对齐：0ms 启动 / 震 120ms / 停 40ms / 震 120ms
        v.vibrate(new long[]{0, 120, 40, 120}, -1);
      }
    });
  }

  private void saveScanResult(ScanResult scanResult) {
    bgExecutor.execute(() -> database.scanResultDao().insert(scanResult));
  }

  private void updateUI() {
    String countText = "已扫描: " + scanResults.size() + " 个";
    countTextView.setText(countText);
  }

  private void exportCurrentBatch() {
    new AlertDialog.Builder(this)
        .setTitle("选择导出范围")
        .setItems(new String[] {
            "导出今天未导出的记录",
            "导出全部未导出的记录"
        }, (dialog, which) -> exportUnexported(which == 0))
        .setNegativeButton("取消", null)
        .show();
  }

  private void exportUnexported(boolean todayOnly) {
    new Thread(() -> {
      try {
        List<ScanResult> data;
        String type;
        if (todayOnly) {
          java.util.Calendar c = java.util.Calendar.getInstance();
          c.set(java.util.Calendar.HOUR_OF_DAY, 0);
          c.set(java.util.Calendar.MINUTE, 0);
          c.set(java.util.Calendar.SECOND, 0);
          c.set(java.util.Calendar.MILLISECOND, 0);
          long startMs = c.getTimeInMillis();
          long endMs = System.currentTimeMillis();
          data = database.scanResultDao().getUnexportedInRange(startMs, endMs);
          type = "今天";
        } else {
          data = database.scanResultDao().getAllUnexported();
          type = "全部";
        }

        if (data == null || data.isEmpty()) {
          runOnUiThread(() ->
              Toast.makeText(this, "没有未导出的记录", Toast.LENGTH_SHORT).show());
          return;
        }

        // 先写文件成功后再标记已导出：避免 ExcelExporter 抛异常时记录被错误标记为已导出
        ExcelExporter.ExportResult result =
            ExcelExporter.export(this, data, "批量扫描结果", type);

        // 即使是被过滤的无效记录也标记为已导出，避免下次重复出现
        List<Integer> ids = new ArrayList<>();
        for (ScanResult r : data) ids.add(r.getId());
        database.scanResultDao().markExportedByIds(ids);

        final String toastMsg = result.skippedCount > 0
            ? "已导出 " + result.exportedCount + " 条（过滤 " + result.skippedCount + " 条无效记录）:\n"
                + result.file.getAbsolutePath()
            : "已导出 " + result.exportedCount + " 条到:\n" + result.file.getAbsolutePath();
        runOnUiThread(() -> {
          Toast.makeText(this, toastMsg, Toast.LENGTH_LONG).show();
          shareExcelFile(result.file);
        });
      } catch (Exception e) {
        android.util.Log.e("BatchScanActivity", "导出失败", e);
        runOnUiThread(() ->
            Toast.makeText(this, "导出失败: " + e.getMessage(), Toast.LENGTH_LONG).show());
      }
    }).start();
  }

  private void shareExcelFile(File file) {
    try {
      if (!file.exists() || !file.canRead()) {
        Toast.makeText(this, "文件不存在或无法读取", Toast.LENGTH_SHORT).show();
        return;
      }

      Intent intent = new Intent(Intent.ACTION_SEND);
      intent.setType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");

      try {
        Uri fileUri = androidx.core.content.FileProvider.getUriForFile(
            this,
            getPackageName() + ".fileprovider",
            file);

        intent.putExtra(Intent.EXTRA_STREAM, fileUri);
        intent.putExtra(Intent.EXTRA_SUBJECT, "批量扫描结果导出");
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);

        startActivity(Intent.createChooser(intent, "分享Excel文件"));

      } catch (Exception providerException) {
        try {
          Uri fileUri = Uri.fromFile(file);
          intent.putExtra(Intent.EXTRA_STREAM, fileUri);
          intent.putExtra(Intent.EXTRA_SUBJECT, "批量扫描结果导出");

          startActivity(Intent.createChooser(intent, "分享Excel文件"));
        } catch (Exception directUriException) {
          Toast.makeText(this, "文件已保存到:\n" + file.getAbsolutePath(), Toast.LENGTH_LONG).show();
        }
      }
    } catch (Exception e) {
      Toast.makeText(this, "分享文件失败: " + e.getMessage(), Toast.LENGTH_SHORT).show();
    }
  }

  @Override
  public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions,
      @NonNull int[] grantResults) {
    super.onRequestPermissionsResult(requestCode, permissions, grantResults);

    if (requestCode == CAMERA_PERMISSION_REQUEST) {
      if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
        startScanning();
      } else {
        Toast.makeText(this, "需要摄像头权限才能扫描二维码", Toast.LENGTH_SHORT).show();
        finish();
      }
    }
  }

  @Override
  protected void onResume() {
    super.onResume();
    if (barcodeView != null && isScanning) {
      barcodeView.resume();
    }
  }

  @Override
  protected void onPause() {
    super.onPause();
    if (barcodeView != null) {
      barcodeView.pause();
    }
  }

  @Override
  protected void onDestroy() {
    super.onDestroy();
    bgExecutor.shutdown();
    if (toneGen != null) {
      toneGen.release();
      toneGen = null;
    }
  }

  @Override
  public void onBackPressed() {
    if (scanResults.size() > 0) {
      Toast.makeText(this, "批量扫描完成，共扫描 " + scanResults.size() + " 个二维码",
          Toast.LENGTH_LONG).show();
    }
    super.onBackPressed();
  }
}
