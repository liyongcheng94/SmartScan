package com.willli.smart_scan;

import android.content.Context;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import java.io.File;
import java.io.FileOutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * 共享的 Excel 导出工具：按财务场景固定列布局，应用宋体 10 号字体。
 *
 * 列布局：
 *   A(0) 序号
 *   B(1) 开票时间
 *   C(2) 发票号码
 *   D-G(3-6) 留空占位
 *   H(7) 价税合计
 *   I(8) 交票时间（导出当天 yyyy-MM-dd）
 */
public class ExcelExporter {
  private static final String FONT_NAME = "宋体";
  private static final short FONT_SIZE = 10;
  private static final String SHEET_NAME = "扫描结果";

  public static File export(Context ctx, List<ScanResult> data, String filePrefix, String exportType)
      throws Exception {
    Workbook workbook = new XSSFWorkbook();
    try {
      Sheet sheet = workbook.createSheet(SHEET_NAME);

      Font font = workbook.createFont();
      font.setFontName(FONT_NAME);
      font.setFontHeightInPoints(FONT_SIZE);
      CellStyle style = workbook.createCellStyle();
      style.setFont(font);

      Row header = sheet.createRow(0);
      setCell(header, 0, "序号", style);
      setCell(header, 1, "开票时间", style);
      setCell(header, 2, "发票号码", style);
      // 3-6 留空（无表头）
      setCell(header, 7, "价税合计", style);
      setCell(header, 8, "交票时间", style);

      String todayStr = new SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(new Date());

      for (int i = 0; i < data.size(); i++) {
        ScanResult r = data.get(i);
        Row row = sheet.createRow(i + 1);
        String[] info = parseInvoiceInfo(r.getContent());

        setCell(row, 0, String.valueOf(i + 1), style);   // A 序号
        setCell(row, 1, info[2], style);                 // B 开票时间
        setCell(row, 2, info[0], style);                 // C 发票号码
        // D-G (3-6) 留空，不创建 cell
        setCell(row, 7, info[1], style);                 // H 价税合计
        setCell(row, 8, todayStr, style);                // I 交票时间
      }

      // 列宽（POI 单位 = 1/256 字符宽度）
      sheet.setColumnWidth(0, 6 * 256);
      sheet.setColumnWidth(1, 14 * 256);
      sheet.setColumnWidth(2, 22 * 256);
      // 3-6 默认宽
      sheet.setColumnWidth(7, 14 * 256);
      sheet.setColumnWidth(8, 14 * 256);

      File dir = new File(ctx.getExternalFilesDir(null), "exports");
      if (!dir.exists() && !dir.mkdirs()) {
        throw new RuntimeException("无法创建导出目录");
      }
      String fileName = filePrefix + "_" + exportType + "_"
          + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(new Date())
          + ".xlsx";
      File file = new File(dir, fileName);

      try (FileOutputStream out = new FileOutputStream(file)) {
        workbook.write(out);
      }
      return file;
    } finally {
      try { workbook.close(); } catch (Exception ignored) { }
    }
  }

  private static void setCell(Row row, int col, String value, CellStyle style) {
    Cell c = row.createCell(col);
    c.setCellValue(value == null ? "" : value);
    c.setCellStyle(style);
  }

  /**
   * 解析二维码内容提取发票信息。
   * 输入示例（合成数据，非真实发票）："01,xxx,xxx,12345678,99.99,20260704,..."
   * 输出：[发票号码, 金额(价税合计), 开票日期(yyyy-MM-dd)]
   * 日期字段若为 8 位数字（如 20260704）会被格式化为 2026-07-04；否则原样返回。
   */
  static String[] parseInvoiceInfo(String content) {
    String[] result = { "", "", "" };
    if (content == null || content.trim().isEmpty()) {
      return result;
    }
    try {
      String[] parts = content.split(",");
      if (parts.length >= 6) {
        if (parts.length > 3 && parts[3] != null && !parts[3].trim().isEmpty()) {
          result[0] = parts[3].trim(); // 发票号码
        }
        if (parts.length > 4 && parts[4] != null && !parts[4].trim().isEmpty()) {
          result[1] = parts[4].trim(); // 金额（价税合计）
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
