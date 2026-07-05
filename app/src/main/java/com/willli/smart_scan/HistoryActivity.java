package com.willli.smart_scan;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.widget.Button;
import android.widget.Toast;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class HistoryActivity extends AppCompatActivity {
  private ScanDatabase database;
  private RecyclerView recyclerView;
  private HistoryAdapter adapter;
  private Button exportButton;
  private Button clearButton;
  private List<ScanResult> allResults;

  @Override
  protected void onCreate(Bundle savedInstanceState) {
    super.onCreate(savedInstanceState);
    setContentView(R.layout.activity_history);

    database = ScanDatabase.getDatabase(this);

    initViews();
    loadHistory();
  }

  private void initViews() {
    recyclerView = findViewById(R.id.recycler_view);
    exportButton = findViewById(R.id.export_button);
    clearButton = findViewById(R.id.clear_button);

    recyclerView.setLayoutManager(new LinearLayoutManager(this));

    exportButton.setOnClickListener(v -> showExportOptionsDialog());
    clearButton.setOnClickListener(v -> showClearConfirmDialog());
  }

  private void loadHistory() {
    new Thread(() -> {
      allResults = database.scanResultDao().getAllScanResults();
      runOnUiThread(() -> {
        adapter = new HistoryAdapter(allResults, this::onItemClick);
        recyclerView.setAdapter(adapter);
      });
    }).start();
  }

  private void onItemClick(ScanResult scanResult) {
    String[] invoiceInfo = parseInvoiceInfo(scanResult.getContent());

    StringBuilder detailMessage = new StringBuilder();
    detailMessage.append("内容: ").append(scanResult.getContent()).append("\n")
        .append("格式: ").append(scanResult.getFormat()).append("\n")
        .append("时间: ").append(new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
            .format(new Date(scanResult.getTimestamp())))
        .append("\n")
        .append("批次: ").append(scanResult.getBatchId())
        .append("\n")
        .append("已导出: ").append(scanResult.isExported() ? "是" : "否");

    if (!invoiceInfo[0].isEmpty() || !invoiceInfo[1].isEmpty() || !invoiceInfo[2].isEmpty()) {
      detailMessage.append("\n\n--- 发票信息 ---");
      if (!invoiceInfo[0].isEmpty()) {
        detailMessage.append("\n发票号码: ").append(invoiceInfo[0]);
      }
      if (!invoiceInfo[1].isEmpty()) {
        detailMessage.append("\n金额: ").append(invoiceInfo[1]);
      }
      if (!invoiceInfo[2].isEmpty()) {
        detailMessage.append("\n日期: ").append(invoiceInfo[2]);
      }
    }

    new AlertDialog.Builder(this)
        .setTitle("扫描结果详情")
        .setMessage(detailMessage.toString())
        .setPositiveButton("复制", (dialog, which) -> {
          android.content.ClipboardManager clipboard = (android.content.ClipboardManager) getSystemService(
              CLIPBOARD_SERVICE);
          android.content.ClipData clip = android.content.ClipData.newPlainText("scan_result", scanResult.getContent());
          clipboard.setPrimaryClip(clip);
          Toast.makeText(this, "已复制到剪贴板", Toast.LENGTH_SHORT).show();
        })
        .setNegativeButton("关闭", null)
        .show();
  }

  private void showExportOptionsDialog() {
    if (allResults == null || allResults.isEmpty()) {
      Toast.makeText(this, "没有数据可导出", Toast.LENGTH_SHORT).show();
      return;
    }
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
            ExcelExporter.export(this, data, "扫描结果", type);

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
        android.util.Log.e("HistoryActivity", "导出失败", e);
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
        intent.putExtra(Intent.EXTRA_SUBJECT, "扫描结果导出");
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);

        startActivity(Intent.createChooser(intent, "分享Excel文件"));
      } catch (Exception providerException) {
        try {
          Uri fileUri = Uri.fromFile(file);
          intent.putExtra(Intent.EXTRA_STREAM, fileUri);
          intent.putExtra(Intent.EXTRA_SUBJECT, "扫描结果导出");
          startActivity(Intent.createChooser(intent, "分享Excel文件"));
        } catch (Exception directUriException) {
          openFileLocation(file);
        }
      }
    } catch (Exception e) {
      Toast.makeText(this, "分享文件失败: " + e.getMessage(), Toast.LENGTH_SHORT).show();
    }
  }

  private void openFileLocation(File file) {
    try {
      Intent intent = new Intent(Intent.ACTION_VIEW);
      intent.setDataAndType(Uri.fromFile(file.getParentFile()), "resource/folder");

      if (intent.resolveActivityInfo(getPackageManager(), 0) != null) {
        startActivity(intent);
      } else {
        Toast.makeText(this, "文件已保存到:\n" + file.getAbsolutePath(), Toast.LENGTH_LONG).show();
      }
    } catch (Exception e) {
      Toast.makeText(this, "文件已保存，但无法自动打开\n路径: " + file.getAbsolutePath(),
          Toast.LENGTH_LONG).show();
    }
  }

  private void showClearConfirmDialog() {
    new AlertDialog.Builder(this)
        .setTitle("确认清空")
        .setMessage("确定要清空所有历史记录吗？此操作不可恢复。")
        .setPositiveButton("确定", (dialog, which) -> clearAllHistory())
        .setNegativeButton("取消", null)
        .show();
  }

  private void clearAllHistory() {
    new Thread(() -> {
      database.scanResultDao().deleteAll();
      runOnUiThread(() -> {
        allResults.clear();
        adapter.notifyDataSetChanged();
        Toast.makeText(this, "历史记录已清空", Toast.LENGTH_SHORT).show();
      });
    }).start();
  }

  /**
   * 详情对话框的发票信息解析（与 ExcelExporter.parseInvoiceInfo 行为一致）。
   * 输入示例（合成数据）："01,xxx,xxx,INV000123,99.99,20260704,..."
   */
  private String[] parseInvoiceInfo(String content) {
    String[] result = { "", "", "" };
    if (content == null || content.trim().isEmpty()) {
      return result;
    }
    try {
      String[] parts = content.split(",");
      if (parts.length >= 6) {
        if (parts.length > 3 && parts[3] != null && !parts[3].trim().isEmpty()) {
          result[0] = parts[3].trim();
        }
        if (parts.length > 4 && parts[4] != null && !parts[4].trim().isEmpty()) {
          result[1] = parts[4].trim();
        }
        if (parts.length > 5 && parts[5] != null && !parts[5].trim().isEmpty()) {
          String s = parts[5].trim();
          if (s.matches("\\d{8}")) {
            result[2] = s.substring(0, 4) + "-" + s.substring(4, 6) + "-" + s.substring(6, 8);
          } else {
            result[2] = s;
          }
        }
      }
    } catch (Exception ignored) { }
    return result;
  }
}
