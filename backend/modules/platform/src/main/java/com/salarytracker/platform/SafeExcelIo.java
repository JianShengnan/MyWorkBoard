package com.salarytracker.platform;

import org.apache.poi.hssf.usermodel.HSSFWorkbook;
import org.apache.poi.openxml4j.opc.OPCPackage;
import org.apache.poi.openxml4j.util.ZipSecureFile;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.CellReference;
import org.apache.poi.util.XMLHelper;
import org.apache.poi.xssf.eventusermodel.ReadOnlySharedStringsTable;
import org.apache.poi.xssf.eventusermodel.XSSFReader;
import org.apache.poi.xssf.eventusermodel.XSSFSheetXMLHandler;
import org.apache.poi.xssf.model.StylesTable;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.apache.poi.xssf.usermodel.XSSFComment;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import org.xml.sax.XMLReader;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 安全的 Excel 流式读写工具（基于 Apache POI 5.2.5）：
 * - 校验 OOXML (.xlsx) / OLE2 (.xls) 魔数，拒绝伪装扩展名的 CSV/HTML/XML；
 * - 配置 ZipSecureFile 防 Zip Bomb；
 * - 使用 SAX/SXSSF 流式读写并限制 Sheet 数与总行数，避免 DOM OOM。
 */
public final class SafeExcelIo {
    private static final byte[] XLSX_MAGIC = {0x50, 0x4B, 0x03, 0x04};
    private static final byte[] XLS_MAGIC = {
            (byte) 0xD0, (byte) 0xCF, 0x11, (byte) 0xE0,
            (byte) 0xA1, (byte) 0xB1, 0x1A, (byte) 0xE1
    };

    static {
        ZipSecureFile.setMinInflateRatio(0.01d);
        ZipSecureFile.setMaxEntrySize(64L * 1024 * 1024);
        ZipSecureFile.setMaxFileCount(1000L);
    }

    private SafeExcelIo() {
    }

    public enum Format {
        XLSX, XLS
    }

    public record SheetRow(String sheetName, int rowNumber, Map<Integer, String> cells) {
    }

    public record SheetData(String sheetName, List<String> headers, List<List<String>> rows) {
    }

    @FunctionalInterface
    public interface RowVisitor {
        void onRow(SheetRow row);
    }

    private static final class RowLimitExceeded extends RuntimeException {
        private RowLimitExceeded(String message) {
            super(message);
        }
    }

    /** 校验文件头魔数并返回真实 Excel 格式。 */
    public static Format detectAndValidateFormat(byte[] bytes) {
        if (bytes == null || bytes.length < 4) {
            throw new IllegalArgumentException("不支持的 Excel 文件格式（仅支持标准 .xlsx / .xls 文件）");
        }
        if (startsWith(bytes, XLSX_MAGIC)) {
            return Format.XLSX;
        }
        if (startsWith(bytes, XLS_MAGIC)) {
            return Format.XLS;
        }
        throw new IllegalArgumentException("不支持的 Excel 文件格式（仅支持标准 .xlsx / .xls 文件）");
    }

    /**
     * 流式读取 Excel 工作簿中的所有 Sheet。
     *
     * @param bytes     原始文件字节
     * @param maxSheets 最大 Sheet 数
     * @param maxRows   总数据行数上限（超出立即中断解析并抛 IllegalArgumentException；&lt;=0 表示不限制）
     * @param visitor   行回调（rowNumber 从 1 开始，cells 列索引从 0 开始）
     */
    public static void readSheets(byte[] bytes, int maxSheets, int maxRows, RowVisitor visitor) {
        Format format = detectAndValidateFormat(bytes);
        if (format == Format.XLSX) {
            readXlsx(bytes, maxSheets, maxRows, visitor);
        } else {
            readXls(bytes, maxSheets, maxRows, visitor);
        }
    }

    private static void readXlsx(byte[] bytes, int maxSheets, int maxRows, RowVisitor visitor) {
        DataFormatter formatter = new DataFormatter(Locale.ROOT);
        int[] totalVisited = {0};
        try (OPCPackage pkg = OPCPackage.open(new ByteArrayInputStream(bytes))) {
            XSSFReader reader = new XSSFReader(pkg);
            ReadOnlySharedStringsTable sharedStrings = new ReadOnlySharedStringsTable(pkg, false);
            StylesTable styles = reader.getStylesTable();
            XSSFReader.SheetIterator sheets = (XSSFReader.SheetIterator) reader.getSheetsData();
            int sheetCount = 0;
            while (sheets.hasNext()) {
                try (InputStream sheetStream = sheets.next()) {
                    sheetCount++;
                    if (maxSheets > 0 && sheetCount > maxSheets) {
                        throw new IllegalArgumentException("Sheet 数不能超过 " + maxSheets);
                    }
                    String sheetName = sheets.getSheetName();
                    XMLReader xmlReader = XMLHelper.newXMLReader();
                    XSSFSheetXMLHandler.SheetContentsHandler contentsHandler = new XSSFSheetXMLHandler.SheetContentsHandler() {
                        private Map<Integer, String> currentCells;
                        private int lastCol = -1;

                        @Override
                        public void startRow(int rowNum) {
                            currentCells = new LinkedHashMap<>();
                            lastCol = -1;
                        }

                        @Override
                        public void endRow(int rowNum) {
                            if (currentCells == null) return;
                            totalVisited[0]++;
                            if (maxRows > 0 && totalVisited[0] > maxRows) {
                                throw new RowLimitExceeded("单次导入最多 " + maxRows + " 行");
                            }
                            visitor.onRow(new SheetRow(sheetName, rowNum + 1, currentCells));
                            currentCells = null;
                        }

                        @Override
                        public void cell(String cellReference, String formattedValue, XSSFComment comment) {
                            if (currentCells == null) return;
                            int col = cellReference != null
                                    ? new CellReference(cellReference).getCol()
                                    : lastCol + 1;
                            lastCol = col;
                            currentCells.put(col, formattedValue == null ? "" : formattedValue);
                        }
                    };
                    xmlReader.setContentHandler(new XSSFSheetXMLHandler(
                            styles, null, sharedStrings, contentsHandler, formatter, false));
                    xmlReader.parse(new InputSource(sheetStream));
                }
            }
        } catch (IllegalArgumentException exception) {
            throw exception;
        } catch (RowLimitExceeded exception) {
            throw new IllegalArgumentException(exception.getMessage(), exception);
        } catch (SAXException exception) {
            if (exception.getException() instanceof IllegalArgumentException iae) throw iae;
            if (exception.getException() instanceof RowLimitExceeded rle) {
                throw new IllegalArgumentException(rle.getMessage(), rle);
            }
            throw new IllegalArgumentException("无法读取 XLSX 文件", exception);
        } catch (Exception exception) {
            throw new IllegalArgumentException("无法读取 XLSX 文件", exception);
        }
    }

    private static void readXls(byte[] bytes, int maxSheets, int maxRows, RowVisitor visitor) {
        DataFormatter formatter = new DataFormatter(Locale.ROOT);
        int totalVisited = 0;
        try (Workbook workbook = new HSSFWorkbook(new ByteArrayInputStream(bytes))) {
            if (maxSheets > 0 && workbook.getNumberOfSheets() > maxSheets) {
                throw new IllegalArgumentException("Sheet 数不能超过 " + maxSheets);
            }
            for (Sheet sheet : workbook) {
                String sheetName = sheet.getSheetName();
                int first = sheet.getFirstRowNum();
                int last = sheet.getLastRowNum();
                for (int rowIndex = first; rowIndex <= last; rowIndex++) {
                    Row row = sheet.getRow(rowIndex);
                    if (row == null) continue;
                    Map<Integer, String> cells = new LinkedHashMap<>();
                    for (Cell cell : row) {
                        cells.put(cell.getColumnIndex(), formatter.formatCellValue(cell));
                    }
                    totalVisited++;
                    if (maxRows > 0 && totalVisited > maxRows) {
                        throw new IllegalArgumentException("单次导入最多 " + maxRows + " 行");
                    }
                    visitor.onRow(new SheetRow(sheetName, rowIndex + 1, cells));
                }
            }
        } catch (IllegalArgumentException exception) {
            throw exception;
        } catch (Exception exception) {
            throw new IllegalArgumentException("无法读取 XLS 文件", exception);
        }
    }

    /** 流式写出单 Sheet 的 .xlsx 文件。 */
    public static byte[] writeXlsx(String sheetName, List<String> headers, List<List<String>> rows) {
        return writeXlsxSheets(List.of(new SheetData(sheetName, headers, rows)));
    }

    /** 流式写出多 Sheet 的 .xlsx 文件。 */
    public static byte[] writeXlsxSheets(List<SheetData> sheets) {
        try (SXSSFWorkbook workbook = new SXSSFWorkbook(100);
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            try {
                for (SheetData data : sheets) {
                    Sheet sheet = workbook.createSheet(data.sheetName());
                    int rowIndex = 0;
                    if (data.headers() != null && !data.headers().isEmpty()) {
                        Row headerRow = sheet.createRow(rowIndex++);
                        for (int col = 0; col < data.headers().size(); col++) {
                            headerRow.createCell(col).setCellValue(safeText(data.headers().get(col)));
                        }
                    }
                    if (data.rows() != null) {
                        for (List<String> values : data.rows()) {
                            Row row = sheet.createRow(rowIndex++);
                            if (values == null) continue;
                            for (int col = 0; col < values.size(); col++) {
                                row.createCell(col).setCellValue(safeText(values.get(col)));
                            }
                        }
                    }
                }
                workbook.write(output);
                return output.toByteArray();
            } finally {
                workbook.dispose();
            }
        } catch (IOException exception) {
            throw new IllegalStateException("生成 Excel 文件失败", exception);
        }
    }

    private static boolean startsWith(byte[] bytes, byte[] prefix) {
        if (bytes.length < prefix.length) return false;
        for (int i = 0; i < prefix.length; i++) {
            if (bytes[i] != prefix[i]) return false;
        }
        return true;
    }

    private static String safeText(String value) {
        return value == null ? "" : value;
    }
}
