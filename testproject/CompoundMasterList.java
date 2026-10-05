package com.ptgt.tireMasterlist;

//Compound Masterlist Generator (16072025)

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStreamReader;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.Hashtable;
import java.util.List;
import java.util.Map;

import jxl.Cell;
import jxl.CellView;
import jxl.Workbook;
import jxl.WorkbookSettings;
import jxl.format.Alignment;
import jxl.format.Border;
import jxl.format.BorderLineStyle;
import jxl.format.Colour;
import jxl.format.UnderlineStyle;
import jxl.write.Label;
import jxl.write.WritableCellFormat;
import jxl.write.WritableFont;
import jxl.write.WritableSheet;
import jxl.write.WritableWorkbook;

import net.sf.json.JSONArray;
import net.sf.json.JSONObject;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.commands.ExecutionException;

import com.giti.rac.report.WaitingDialog;
import com.ibm.icu.text.DecimalFormat;
import com.teamcenter.rac.aif.AbstractAIFOperation;
import com.teamcenter.rac.aif.AbstractAIFUIApplication;
import com.teamcenter.rac.aif.kernel.AIFComponentContext;
import com.teamcenter.rac.aifrcp.AIFUtility;
import com.teamcenter.rac.kernel.TCComponent;
import com.teamcenter.rac.kernel.TCComponentBOMLine;
import com.teamcenter.rac.kernel.TCComponentBOMView;
import com.teamcenter.rac.kernel.TCComponentBOMViewRevision;
import com.teamcenter.rac.kernel.TCComponentBOMWindow;
import com.teamcenter.rac.kernel.TCComponentBOMWindowType;
import com.teamcenter.rac.kernel.TCComponentDataset;
import com.teamcenter.rac.kernel.TCComponentFolder;
import com.teamcenter.rac.kernel.TCComponentICO;
import com.teamcenter.rac.kernel.TCComponentItem;
import com.teamcenter.rac.kernel.TCComponentItemRevision;
import com.teamcenter.rac.kernel.TCComponentItemType;
import com.teamcenter.rac.kernel.TCComponentQuery;
import com.teamcenter.rac.kernel.TCComponentQueryType;
import com.teamcenter.rac.kernel.TCComponentReleaseStatus;
import com.teamcenter.rac.kernel.TCException;
import com.teamcenter.rac.kernel.TCQueryClause;
import com.teamcenter.rac.kernel.TCSession;
import com.teamcenter.rac.kernel.TCTypeService;
import com.teamcenter.rac.kernel.ics.ICSProperty;
import com.teamcenter.rac.kernel.ics.ICSPropertyDescription;
import com.teamcenter.rac.ui.common.RACUIUtil;
import com.teamcenter.rac.util.Registry;

public class CompoundMasterlistGenerator extends AbstractHandler {
              
	private AbstractAIFUIApplication app = null;
	private TCSession session = null;
	private WaitingDialog	dialog	= null;
	Hashtable<String,String> name = null;
	HashMap<String, String> icoMap = new HashMap<String, String>();
	ArrayList<String> Comps_KTE2 = new ArrayList<String>();
	ArrayList<List<String>> listKTE2 = new ArrayList<List<String>>();

	DecimalFormat df=new DecimalFormat("0.000");
 
	private static void setAutoWidth(WritableSheet sheet) {
		int c = sheet.getColumns(); 
		int r = sheet.getRows();
		int maxWidth = 0;
		for (int col = 0; col < c; col++) {
			maxWidth = 0;
			for (int row = 1; row < r; row++) {
				int cont = sheet.getCell(col, row).getContents().length();
				if (maxWidth < cont) {
					maxWidth = cont;
				}
			}
			sheet.setColumnView(col, maxWidth + 6);
		}
    }
	
    //Reference query structure
	public    final String WHERE_USED_QUERY_NAME = "PTGT_RDCompound"; 
    TCComponentQuery whereUsedQuery = null;
    String[] queryNames = null;
    String[] queryValues = null;
    ArrayList<String> list = new ArrayList<String>();
    ArrayList<String> items = new ArrayList<String>();
	
	public Object execute(ExecutionEvent arg0) throws ExecutionException {
		
		//start time counter
		final long startTime = System.currentTimeMillis();

		TCSession tcSession = RACUIUtil.getTCSession();
		tcSession.queueOperation(new AbstractAIFOperation()	{
			public void executeOperation() throws Exception	{
				app = AIFUtility.getCurrentApplication();
				session = (TCSession) app.getSession();
				String[] QNames		= {WHERE_USED_QUERY_NAME};
				
				dialog = new WaitingDialog(app.getDesktop().getFrame(), "Waiting", "Program being executed...");
				dialog.showDialog();
				dialog.setModal(true);
				
				final String[] groupNames  	= {	
						"PCR",
						"TBR",
						"BIAS",
						"MC",
						"Other"
				};
				
				//set TC status
				session.setStatus("Programme being executed…");
				try {

					//initialize report template & source text
					JSONObject jsonObject = new JSONObject();
					JSONObject jsonContent = new JSONObject();
					SimpleDateFormat dateFormat = new SimpleDateFormat("yyMMdd-hhmmss");
					String xlsFile = "Compound Masterlist Report.xls";
					String xlsDir = System.getProperty("java.io.tmpdir");
					File excelFile = new File(xlsDir + xlsFile);

					WorkbookSettings ws = new WorkbookSettings();
					ws.setEncoding("UTF-16");

					WritableWorkbook wb = Workbook.createWorkbook(excelFile, ws);
					WritableSheet sheet1 = wb.createSheet("Product", 0);
					
					// Cell&Font Format
					WritableFont fontHeader = new WritableFont(WritableFont.TAHOMA, 8, WritableFont.BOLD, false, UnderlineStyle.NO_UNDERLINE);
					WritableCellFormat fHeader = new WritableCellFormat(fontHeader);
					
					fHeader.setAlignment(Alignment.CENTRE);
					fHeader.setBackground(Colour.GOLD);
					fHeader.setBorder(Border.ALL, BorderLineStyle.THIN, Colour.BLACK);
					fHeader.setVerticalAlignment(jxl.format.VerticalAlignment.CENTRE);
					fHeader.setWrap(true);

					WritableFont fontContent = new WritableFont(WritableFont.TAHOMA, 8);
					WritableCellFormat fContent = new WritableCellFormat(fontContent);
					fContent.setAlignment(Alignment.CENTRE);
					fContent.setBorder(Border.ALL, BorderLineStyle.THIN, Colour.BLACK);
					fContent.setVerticalAlignment(jxl.format.VerticalAlignment.CENTRE);
					fContent.setWrap(true);
					
					WritableFont fontContent1 = new WritableFont(WritableFont.TAHOMA, 8);
					WritableCellFormat fContent1 = new WritableCellFormat(fontContent1);
					fContent1.setAlignment(Alignment.CENTRE);
					fContent1.setBorder(Border.ALL, BorderLineStyle.THIN, Colour.BLACK);
					fContent1.setVerticalAlignment(jxl.format.VerticalAlignment.CENTRE);
					//fContent.setWrap(true);
					
					WritableFont fontCont = new WritableFont(WritableFont.TAHOMA, 8, WritableFont.BOLD, false, UnderlineStyle.NO_UNDERLINE);
					WritableCellFormat fCont = new WritableCellFormat(fontCont);
					fCont.setAlignment(Alignment.CENTRE);
					fCont.setBorder(Border.ALL, BorderLineStyle.THIN, Colour.BLACK);
					fCont.setVerticalAlignment(jxl.format.VerticalAlignment.CENTRE);
					fCont.setWrap(true);
					
					WritableFont fontBigCont = new WritableFont(WritableFont.TAHOMA, 10, WritableFont.BOLD, false, UnderlineStyle.NO_UNDERLINE);
					WritableCellFormat fBCont = new WritableCellFormat(fontBigCont);
					fBCont.setAlignment(Alignment.CENTRE);
					fBCont.setBackground(Colour.GOLD);
					fBCont.setBorder(Border.ALL, BorderLineStyle.THIN, Colour.BLACK);
					fBCont.setVerticalAlignment(jxl.format.VerticalAlignment.CENTRE);
					fBCont.setWrap(true);
					
					//---------------Cell Format Sheet 1---------------------
					//---------------------TABLE 1-------------------------//
					sheet1.mergeCells(1, 1, 1, 4);
					sheet1.addCell(new Label(1, 1, "Compound Code", fHeader));
					sheet1.mergeCells(2, 1, 2, 4);
					sheet1.addCell(new Label(2, 1, "Rev. No.", fHeader));
					sheet1.mergeCells(3, 1, 3, 4);
					sheet1.addCell(new Label(3, 1, "Issued Date", fHeader));
					sheet1.mergeCells(4, 1, 4, 4);
					sheet1.addCell(new Label(4, 1, "Released Date", fHeader));
					sheet1.mergeCells(5, 1, 5, 4);
					sheet1.addCell(new Label(5, 1, "Usage", fHeader));
					sheet1.mergeCells(6, 1, 13, 2);
					sheet1.addCell(new Label(6, 1, "Physical Properties", fHeader));
					sheet1.mergeCells(6, 3, 6, 4);
					sheet1.addCell(new Label(6, 3, "Curing Condition", fBCont));
					sheet1.mergeCells(7, 3, 7, 4);
					sheet1.addCell(new Label(7, 3, "Hardness", fBCont));
					sheet1.mergeCells(8, 3, 8, 4);
					sheet1.addCell(new Label(8, 3, "Modulus 10", fBCont));
					sheet1.mergeCells(9, 3, 9, 4);
					sheet1.addCell(new Label(9, 3, "Modulus 100", fBCont));
					sheet1.mergeCells(10, 3, 10, 4);
					sheet1.addCell(new Label(10, 3, "Modulus 300", fBCont));
					sheet1.mergeCells(11, 3, 11, 4);
					sheet1.addCell(new Label(11, 3, "Tensile Strength", fBCont));
					sheet1.mergeCells(12, 3, 12, 4);
					sheet1.addCell(new Label(12, 3, "Eb", fBCont));
					sheet1.mergeCells(13, 3, 13, 4);
					sheet1.addCell(new Label(13, 3, "SpGr", fBCont));
					
					//---------------------TABLE 2-------------------------//
					sheet1.mergeCells(16, 1, 16, 4);
					sheet1.addCell(new Label(16, 1, "Rev. No.", fHeader));
					sheet1.mergeCells(17, 1, 17, 4);
					sheet1.addCell(new Label(17, 1, "Released Date", fHeader));
					sheet1.mergeCells(18, 1, 19, 2);
					sheet1.addCell(new Label(18, 1, "Compound Code", fHeader));
					sheet1.mergeCells(18, 3, 18, 4);
					sheet1.addCell(new Label(18, 3, "", fHeader));
					sheet1.addCell(new Label(19, 3, "Mat. Code", fHeader));
					sheet1.addCell(new Label(19, 4, "Mat. Name", fHeader));
					
					sheet1.mergeCells(20, 1, 137, 1);
					sheet1.addCell(new Label(20, 1, "INGREDIENTS", fHeader));
					
					sheet1.mergeCells(20, 2, 26, 2);
					sheet1.addCell(new Label(20, 2, "NATURAL RUBBER", fBCont));
					sheet1.addCell(new Label(20, 3, "NRAC", fBCont));
					sheet1.addCell(new Label(20, 4, "SIR-20", fBCont));
					sheet1.addCell(new Label(21, 3, "NRAA", fBCont));
					sheet1.addCell(new Label(21, 4, "RSS I", fBCont));
					sheet1.addCell(new Label(22, 3, "NRAB", fBCont));
					sheet1.addCell(new Label(22, 4, "RSS III", fBCont));
					sheet1.addCell(new Label(23, 3, "NRAM", fBCont));
					sheet1.addCell(new Label(23, 4, "RSS III (EUDR)", fBCont));
					sheet1.addCell(new Label(24, 3, "NRAL", fBCont));
					sheet1.addCell(new Label(24, 4, "SIR-20(EUDR)", fBCont));
					sheet1.addCell(new Label(25, 3, "NRAH", fBCont));
					sheet1.addCell(new Label(25, 4, "SIR-10", fBCont));
					sheet1.addCell(new Label(26, 3, "NRAK", fBCont));
					sheet1.addCell(new Label(26, 4, "SIR-10 (EUDR)", fBCont));
					
					sheet1.mergeCells(27, 2, 49, 2);
					sheet1.addCell(new Label(27, 2, "SYNTHETIC RUBBER", fBCont));
					sheet1.addCell(new Label(27, 3, "HRDG", fBCont));
					sheet1.addCell(new Label(27, 4, "BROMOBUTYL X2", fBCont));
					sheet1.addCell(new Label(28, 3, "BRDC", fBCont));
					sheet1.addCell(new Label(28, 4, "BR-1220", fBCont));
					sheet1.addCell(new Label(29, 3, "BRDD", fBCont));
					sheet1.addCell(new Label(29, 4, "BE-1208 LG", fBCont));
					sheet1.addCell(new Label(30, 3, "BRDI", fBCont));
					sheet1.addCell(new Label(30, 4, "BUNA CB-22", fBCont));
					sheet1.addCell(new Label(31, 3, "BRDE", fBCont));
					sheet1.addCell(new Label(31, 4, "BUNA CB-60", fBCont));
					sheet1.addCell(new Label(32, 3, "SBDA", fBCont));
					sheet1.addCell(new Label(32, 4, "SBR-1502", fBCont));
					sheet1.addCell(new Label(33, 3, "SBEA", fBCont));
					sheet1.addCell(new Label(33, 4, "SBR-1723", fBCont));
					sheet1.addCell(new Label(34, 3, "SBEF", fBCont));
					sheet1.addCell(new Label(34, 4, "SBR-1783", fBCont));
					sheet1.addCell(new Label(35, 3, "SBEB", fBCont));
					sheet1.addCell(new Label(35, 4, "SBR-1739", fBCont));
					sheet1.addCell(new Label(36, 3, "SBEG", fBCont));
					sheet1.addCell(new Label(36, 4, "SBR-1789", fBCont));
					sheet1.addCell(new Label(37, 3, "SBDB", fBCont));
					sheet1.addCell(new Label(37, 4, "SBR-1712", fBCont));
					sheet1.addCell(new Label(38, 3, "SBDE", fBCont));
					sheet1.addCell(new Label(38, 4, "SBR-1721", fBCont));
					sheet1.addCell(new Label(39, 3, "SBEQ", fBCont));
					sheet1.addCell(new Label(39, 4, "SBR E680", fBCont));
					sheet1.addCell(new Label(40, 3, "SBET", fBCont));
					sheet1.addCell(new Label(40, 4, "SBR-763B", fBCont));
					sheet1.addCell(new Label(41, 3, "HRDF", fBCont));
					sheet1.addCell(new Label(41, 4, "CHLOROBUTYL 1066 HT", fBCont));
					sheet1.addCell(new Label(42, 3, "EPDJ", fBCont));
					sheet1.addCell(new Label(42, 4, "ROYALENE 505", fBCont));
					sheet1.addCell(new Label(43, 3, "SBED", fBCont));
					sheet1.addCell(new Label(43, 4, "VSL 5025-2HM", fBCont));
					sheet1.addCell(new Label(44, 3, "SBEH", fBCont));
					sheet1.addCell(new Label(44, 4, "SE SLR 4630", fBCont));
					sheet1.addCell(new Label(45, 3, "SBEE", fBCont));
					sheet1.addCell(new Label(45, 4, "VSL 2438-2HM", fBCont));
					sheet1.addCell(new Label(46, 3, "SBEV", fBCont));
					sheet1.addCell(new Label(46, 4, "VSL 4526", fBCont));
					sheet1.addCell(new Label(47, 3, "SBER", fBCont));
					sheet1.addCell(new Label(47, 4, "SLR 4602", fBCont));
					sheet1.addCell(new Label(48, 3, "SBEK", fBCont));
					sheet1.addCell(new Label(48, 4, "JSR HP 755", fBCont));
					sheet1.addCell(new Label(49, 3, "SBEX", fBCont));
					sheet1.addCell(new Label(49, 4, "JSR HPR 850 R", fBCont));
					
					sheet1.mergeCells(50, 2, 56, 2);
					sheet1.addCell(new Label(50, 2, "Carbon Black", fBCont));
					sheet1.addCell(new Label(50, 3, "CBAR", fBCont));
					sheet1.addCell(new Label(50, 4, "N-115", fBCont));
					sheet1.addCell(new Label(51, 3, "CBAA", fBCont));
					sheet1.addCell(new Label(51, 4, "ISAF N-220", fBCont));
					sheet1.addCell(new Label(52, 3, "CBAM", fBCont));
					sheet1.addCell(new Label(52, 4, "N-234", fBCont));
					sheet1.addCell(new Label(53, 3, "CBAB", fBCont));
					sheet1.addCell(new Label(53, 4, "LS-HAF N-326", fBCont));
					sheet1.addCell(new Label(54, 3, "CBAC", fBCont));
					sheet1.addCell(new Label(54, 4, "HAF N-330", fBCont));
					sheet1.addCell(new Label(55, 3, "CBAN", fBCont));
					sheet1.addCell(new Label(55, 4, "N-375", fBCont));
					sheet1.addCell(new Label(56, 3, "CBAF", fBCont));
					sheet1.addCell(new Label(56, 4, "GPF N-660", fBCont));
					 
					sheet1.addCell(new Label(57, 2, "Peptizer", fBCont));
					sheet1.addCell(new Label(57, 3, "PEGA", fBCont));
					sheet1.addCell(new Label(57, 4, "RENACIT 11", fBCont));
					
					sheet1.mergeCells(58, 2, 66, 2);
					sheet1.addCell(new Label(58, 2, "Filler", fBCont));
					sheet1.addCell(new Label(58, 3, "CWEI", fBCont));
					sheet1.addCell(new Label(58, 4, "PAI IAN HWA CC", fBCont));
					sheet1.addCell(new Label(59, 3, "CWEH", fBCont));
					sheet1.addCell(new Label(59, 4, "CROWN CLAY", fBCont));
					sheet1.addCell(new Label(60, 3, "CBAP", fBCont));
					sheet1.addCell(new Label(60, 4, "NUCAP 290W", fBCont));
					sheet1.addCell(new Label(61, 3, "CWEJ", fBCont));
					sheet1.addCell(new Label(61, 4, "TITANIUM DIOXIDE", fBCont));
					sheet1.addCell(new Label(62, 3, "CWEC", fBCont));
					sheet1.addCell(new Label(62, 4, "CaCO3 LIGHT", fBCont));
					sheet1.addCell(new Label(63, 3, "CWEM", fBCont));
					sheet1.addCell(new Label(63, 4, "ULTRASIL 7000 GR", fBCont));
					sheet1.addCell(new Label(64, 3, "CWES", fBCont));
					sheet1.addCell(new Label(64, 4, "ZEOSIL MP 1165", fBCont));
					sheet1.addCell(new Label(65, 3, "CBCD", fBCont));
					sheet1.addCell(new Label(65, 4, "LIONITE CB", fBCont));
					sheet1.addCell(new Label(66, 3, "CWEO", fBCont));
					sheet1.addCell(new Label(66, 4, "ULTRASIL 9100", fBCont));
					
					sheet1.mergeCells(67, 2, 70, 2);
					sheet1.addCell(new Label(67, 2, "Activator", fBCont));
					sheet1.addCell(new Label(67, 3, "ACAA", fBCont));
					sheet1.addCell(new Label(67, 4, "ZINC OXIDE", fBCont));
					sheet1.addCell(new Label(68, 3, "ACAC", fBCont));
					sheet1.addCell(new Label(68, 4, "STEARIC ACID", fBCont));
					sheet1.addCell(new Label(69, 3, "REHD", fBCont));
					sheet1.addCell(new Label(69, 4, "MAGNESIUM OXIDE", fBCont));
					sheet1.addCell(new Label(70, 3, "ACAE", fBCont));
					sheet1.addCell(new Label(70, 4, "PEG 3350", fBCont));
					
					sheet1.mergeCells(71, 2, 79, 2);
					sheet1.addCell(new Label(71, 2, "Antiozonant/Antioxidant", fBCont));
					sheet1.addCell(new Label(71, 3, "ANEA", fBCont));
					sheet1.addCell(new Label(71, 4, "6PPD", fBCont));
					sheet1.addCell(new Label(72, 3, "ANEK", fBCont));
					sheet1.addCell(new Label(72, 4, "DTPD", fBCont));
					sheet1.addCell(new Label(73, 3, "ANEB", fBCont));
					sheet1.addCell(new Label(73, 4, "TMQ", fBCont));
					sheet1.addCell(new Label(74, 3, "ANEP", fBCont));
					sheet1.addCell(new Label(74, 4, "TMQ HP", fBCont));
					sheet1.addCell(new Label(75, 3, "ANEE", fBCont));
					sheet1.addCell(new Label(75, 4, "OKERIN 2122H", fBCont));
					sheet1.addCell(new Label(76, 3, "ANEJ", fBCont));
					sheet1.addCell(new Label(76, 4, "OKERIN 1987/1", fBCont));
					sheet1.addCell(new Label(77, 3, "ANEM", fBCont));
					sheet1.addCell(new Label(77, 4, "OKERIN 15001", fBCont));
					sheet1.addCell(new Label(78, 3, "ANEF", fBCont));
					sheet1.addCell(new Label(78, 4, "PARAFFINE WAX", fBCont));
					sheet1.addCell(new Label(79, 3, "ANEN", fBCont));
					sheet1.addCell(new Label(79, 4, "ANTILUX 111", fBCont));
					
					sheet1.mergeCells(80, 2, 84, 2);
					sheet1.addCell(new Label(80, 2, "Adhesion Promotor", fBCont));
					sheet1.addCell(new Label(80, 3, "TAFN", fBCont));
					sheet1.addCell(new Label(80, 4, "MANOBOND 680C", fBCont));
					sheet1.addCell(new Label(81, 3, "TAGD", fBCont));
					sheet1.addCell(new Label(81, 4, "ELAZTOBOND A-250", fBCont));
					sheet1.addCell(new Label(82, 3, "TAGE", fBCont));
					sheet1.addCell(new Label(82, 4, "RA-65", fBCont));
					sheet1.addCell(new Label(83, 3, "MILB", fBCont));
					sheet1.addCell(new Label(83, 4, "SUMIKANOL 507", fBCont));
					sheet1.addCell(new Label(84, 3, "MILA", fBCont));
					sheet1.addCell(new Label(84, 4, "SUMIKANOL 620", fBCont));
					
					sheet1.mergeCells(85, 2, 95, 2);
					sheet1.addCell(new Label(85, 2, "Processing Aid", fBCont));
					sheet1.addCell(new Label(85, 3, "MILX", fBCont));
					sheet1.addCell(new Label(85, 4, "STRUKTOL A60", fBCont));
					sheet1.addCell(new Label(86, 3, "MILK", fBCont));
					sheet1.addCell(new Label(86, 4, "STRUKTOL EF 44", fBCont));
					sheet1.addCell(new Label(87, 3, "PEGB", fBCont));
					sheet1.addCell(new Label(87, 4, "STRUKTOL HT 105", fBCont));
					sheet1.addCell(new Label(88, 3, "MIKA", fBCont));
					sheet1.addCell(new Label(88, 4, "STRUKTOL HT 204", fBCont));
					sheet1.addCell(new Label(89, 3, "MILW", fBCont));
					sheet1.addCell(new Label(89, 4, "AKTIPLAST PP", fBCont));
					sheet1.addCell(new Label(90, 3, "TAFQ", fBCont));
					sheet1.addCell(new Label(90, 4, "COUMARONE RESIN", fBCont));
					sheet1.addCell(new Label(91, 3, "MILM", fBCont));
					sheet1.addCell(new Label(91, 4, "AKTIPLAST ST", fBCont));
					sheet1.addCell(new Label(92, 3, "MILY", fBCont));
					sheet1.addCell(new Label(92, 4, "ULTRABLEND 4000", fBCont));
					sheet1.addCell(new Label(93, 3, "TAFX", fBCont));
					sheet1.addCell(new Label(93, 4, "SYLVATRAXX 6720", fBCont));
					sheet1.addCell(new Label(94, 3, "TAFR", fBCont));
					sheet1.addCell(new Label(94, 4, "SILVATRAXX 4401", fBCont));
					sheet1.addCell(new Label(95, 3, "MIKP", fBCont));
					sheet1.addCell(new Label(95, 4, "AFLUX 37", fBCont));
					
					sheet1.mergeCells(96, 2, 98, 2);
					sheet1.addCell(new Label(96, 2, "Softener", fBCont));
					sheet1.addCell(new Label(96, 3, "LOBA", fBCont));
					sheet1.addCell(new Label(96, 4, "TDAE OIL", fBCont));
					sheet1.addCell(new Label(97, 3, "LOAK", fBCont));
					sheet1.addCell(new Label(97, 4, "PARAFFINIC OIL", fBCont));
					sheet1.addCell(new Label(98, 3, "LOAF", fBCont));
					sheet1.addCell(new Label(98, 4, "DUTREX 737 MB", fBCont));
					
					sheet1.mergeCells(99, 2, 103, 2);
					sheet1.addCell(new Label(99, 2, "Tackifier", fBCont));
					sheet1.addCell(new Label(99, 3, "TAFB", fBCont));
					sheet1.addCell(new Label(99, 4, "ESCOREZ 1102", fBCont));
					sheet1.addCell(new Label(100, 3, "TAFU", fBCont));
					sheet1.addCell(new Label(100, 4, "204 RESIN", fBCont));
					sheet1.addCell(new Label(101, 3, "TAFC", fBCont));
					sheet1.addCell(new Label(101, 4, "SP 1068", fBCont));
					sheet1.addCell(new Label(102, 3, "TAFA", fBCont));
					sheet1.addCell(new Label(102, 4, "KORESIN", fBCont));
					sheet1.addCell(new Label(103, 3, "TAFY", fBCont));
					sheet1.addCell(new Label(103, 4, "IMPERA P1504", fBCont));
					
					sheet1.mergeCells(104, 2, 107, 2);
					sheet1.addCell(new Label(104, 2, "Reinforcing Agent", fBCont));
					sheet1.addCell(new Label(104, 3, "MILD", fBCont));
					sheet1.addCell(new Label(104, 4, "SP 6700", fBCont));
					sheet1.addCell(new Label(105, 3, "MILP", fBCont));
					sheet1.addCell(new Label(105, 4, "X 50-S", fBCont));
					sheet1.addCell(new Label(106, 3, "MILS", fBCont));
					sheet1.addCell(new Label(106, 4, "X 75-S", fBCont));
					sheet1.addCell(new Label(107, 3, "MIKN", fBCont));
					sheet1.addCell(new Label(107, 4, "SILANE NXT", fBCont));
					
					sheet1.mergeCells(108, 2, 109, 2);
					sheet1.addCell(new Label(108, 2, "Pewarna", fBCont));
					sheet1.addCell(new Label(108, 3, "COKC", fBCont));
					sheet1.addCell(new Label(108, 4, "ULTRA MARINE BLUE", fBCont));
					sheet1.addCell(new Label(109, 3, "ANEG", fBCont));
					sheet1.addCell(new Label(109, 4, "NAUGA WHITE", fBCont));
					
					sheet1.mergeCells(110, 2, 112, 2);
					sheet1.addCell(new Label(110, 2, "Curing Agent", fBCont));
					sheet1.addCell(new Label(110, 3, "CABC", fBCont));
					sheet1.addCell(new Label(110, 4, "CRYSTEX 20 OT", fBCont));
					sheet1.addCell(new Label(111, 3, "CABA", fBCont));
					sheet1.addCell(new Label(111, 4, "SULFUR", fBCont));
					sheet1.addCell(new Label(112, 3, "ALCU", fBCont));
					sheet1.addCell(new Label(112, 4, "VULTAC-7 TB", fBCont));
					
					sheet1.mergeCells(113, 2, 125, 2);
					sheet1.addCell(new Label(113, 2, "Accelerator", fBCont));
					sheet1.addCell(new Label(113, 3, "ALCE", fBCont));
					sheet1.addCell(new Label(113, 4, "DCBS", fBCont));
					sheet1.addCell(new Label(114, 3, "ALCK", fBCont));
					sheet1.addCell(new Label(114, 4, "NOCCELER 8", fBCont));
					sheet1.addCell(new Label(115, 3, "ALCN", fBCont));
					sheet1.addCell(new Label(115, 4, "BZ", fBCont));
					sheet1.addCell(new Label(116, 3, "MIKB", fBCont));
					sheet1.addCell(new Label(116, 4, "RHENOGRAN SBR-80", fBCont));
					sheet1.addCell(new Label(117, 3, "ALCA", fBCont));
					sheet1.addCell(new Label(117, 4, "CBS", fBCont));
					sheet1.addCell(new Label(118, 3, "ALCQ", fBCont));
					sheet1.addCell(new Label(118, 4, "TBBS", fBCont));
					sheet1.addCell(new Label(119, 3, "ALCD", fBCont));
					sheet1.addCell(new Label(119, 4, "MBTS", fBCont));
					sheet1.addCell(new Label(120, 3, "ALCR", fBCont));
					sheet1.addCell(new Label(120, 4, "HEXA-80", fBCont));
					sheet1.addCell(new Label(121, 3, "ALCX", fBCont));
					sheet1.addCell(new Label(121, 4, "TBZTD", fBCont));
					sheet1.addCell(new Label(122, 3, "MILQ", fBCont));
					sheet1.addCell(new Label(122, 4, "PERKALINK 900", fBCont));
					sheet1.addCell(new Label(123, 3, "ALCC", fBCont));
					sheet1.addCell(new Label(123, 4, "DPG", fBCont));
					sheet1.addCell(new Label(124, 3, "ALCW", fBCont));
					sheet1.addCell(new Label(124, 4, "ZBEC(100%)", fBCont));
					sheet1.addCell(new Label(125, 3, "ALCH", fBCont));
					sheet1.addCell(new Label(125, 4, "TMTD", fBCont));
					 
					sheet1.addCell(new Label(126, 2, "Retarder", fBCont));
					sheet1.addCell(new Label(126, 3, "REHA", fBCont));
					sheet1.addCell(new Label(126, 4, "PVI", fBCont));
					
					sheet1.mergeCells(127, 2, 134, 2);
					sheet1.addCell(new Label(127, 2, "OES Reject Material", fBCont));
					sheet1.addCell(new Label(127, 3, "MDZ141R", fBCont));
					sheet1.addCell(new Label(127, 4, "OES White(Z141)", fBCont));
					sheet1.addCell(new Label(128, 3, "MDZ128R", fBCont));
					sheet1.addCell(new Label(128, 4, "MDZ128R(tread OES)", fBCont));
					sheet1.addCell(new Label(129, 3, "MDZ161R", fBCont));
					sheet1.addCell(new Label(129, 4, "MDZ161R(Tread OES)", fBCont));
					sheet1.addCell(new Label(130, 3, "MDZ183R", fBCont));
					sheet1.addCell(new Label(130, 4, "Z183R(Z183 OES TREAD COMPOUND)", fBCont));
					sheet1.addCell(new Label(131, 3, "MDZ254R", fBCont));
					sheet1.addCell(new Label(131, 4, "OES Rework MDZ254R", fBCont));
					sheet1.addCell(new Label(132, 3, "MDZ256R", fBCont));
					sheet1.addCell(new Label(132, 4, "SO APEX OES", fBCont));
					sheet1.addCell(new Label(133, 3, "MDZ039R", fBCont));
					sheet1.addCell(new Label(133, 4, "SO Sidewall OES", fBCont));
					sheet1.addCell(new Label(134, 3, "MDZ140R", fBCont));
					sheet1.addCell(new Label(134, 4, "SO TREAD OES", fBCont));
					
					sheet1.mergeCells(135, 2, 137, 2);
					sheet1.addCell(new Label(135, 2, "AUXULIARY", fBCont));
					sheet1.addCell(new Label(135, 3, "SNSB", fBCont));
					sheet1.addCell(new Label(135, 4, "Toluene", fBCont));
					sheet1.addCell(new Label(136, 3, "SNSA", fBCont));
					sheet1.addCell(new Label(136, 4, "SBP-XX", fBCont));
					sheet1.addCell(new Label(137, 3, "SNSE", fBCont));
					sheet1.addCell(new Label(137, 4, "EXXSOL", fBCont));
					
					sheet1.mergeCells(138, 1, 138, 4);
					sheet1.addCell(new Label(138, 1, "AMOUNT", fBCont));
					
					//Queue query
					for(String queryName:QNames){

						ArrayList<TCComponent> tcComps_group = new ArrayList<TCComponent>();
						TCComponentQueryType tcQueryType = (TCComponentQueryType)session.getTypeComponent("ImanQuery");
			        	TCComponentQuery tcQuery_result = (TCComponentQuery) tcQueryType.find(queryName);
						
						if (tcQuery_result != null){
							System.out.println("QUERY "+queryName+": Ready");
						
							TCQueryClause[] clauses = tcQuery_result.describe();
							queryNames = new String[2]; 
							queryValues = new String[2];
							String queryType = "";
							String queryType2 = "";
							int row1 = 5;
							
							for (int i = 0; i < clauses.length; i++)
							{
								if (clauses[i].getAttributeName().equals("object_type"))
								{
									queryNames[0] = clauses[i].getUserEntryNameDisplay();
									queryType = clauses[i].getDefaultValue();
									System.out.println(queryType);
								} 
								else if (clauses[i].getAttributeName().equals("Form:IMAN_master_form_rev.CompoundRevMasterS:data_file.compd_depart"))
								{
									queryNames[1] = clauses[i].getUserEntryNameDisplay();
									//queryType2 = clauses[i].getDefaultValue();
									//System.out.println(queryType2);
								}
							}
							
							for(int i = 0; i < groupNames.length; i++){
								queryValues[0] = queryType;
								queryValues[1] = groupNames[i];
								TCComponent[] tcComps = tcQuery_result.execute(queryNames, queryValues);
								for (TCComponent tcComp : tcComps) {
									//System.out.println("tcComp = "+tcComp);
									tcComps_group.add(tcComp);
								}
							}
							System.out.println("tcComps_group = "+tcComps_group.size());
								for (TCComponent tcComp : tcComps_group) {
									TCComponentItem item = ((TCComponentItemRevision) tcComp).getItem();
									TCComponentItemRevision itemRev = getLatestReleasedRevision(item);
									if (itemRev == null){
										itemRev = item.getLatestItemRevision();
									}
									String itemId = itemRev.getTCProperty("item_id").getStringValue();
									String release = itemRev.getTCProperty("release_status_list").toString();
									//System.out.println(release);
									if(!release.equalsIgnoreCase("Released")){
										continue;
									}
									if (itemId.startsWith("(T)")||itemId.startsWith("Z")){
										continue;
									}
									//if (!itemId.startsWith("D")||!itemId.startsWith("G4")||!itemId.startsWith("AT")||!itemId.startsWith("AC")||!itemId.startsWith("AX")){
									//	continue;
									//}
									if (!list.contains(itemId) ){
										list.add(itemId);
									}else if(list.size() > 1){
										continue;
									}
									//itemId = itemId.replaceAll("DZ", "");
									items.add(itemId);
									//System.out.println("array item ==> "+items);
									Collections.sort(items);
									//System.out.println("After sorting ==> "+items);
									
									//if (!itemId.equalsIgnoreCase("DZ355")){
									//	continue;
									//}
									//System.out.println("item = "+item);
									
									Date issued_date = itemRev.getItem().getTCProperty("creation_date").getDateValue();
									Date mod_date = itemRev.getItem().getTCProperty("last_mod_date").getDateValue();
									SimpleDateFormat dformat = new SimpleDateFormat ("dd-MM-yyy");
									
									
									//Get Classification
									TCComponentICO[] icoss = itemRev.getClassificationObjects();
									for (TCComponentICO ico : icoss) {
										ICSProperty[] icsProperties = ico.getICSProperties(true);
										ICSPropertyDescription[] descs = ico.getICSPropertyDescriptors();
										for (int z = 0; z < descs.length; z++) {
											String Name = descs[z].getDisplayName();
											String Value = icsProperties[z].getValue();
											//System.out.println(Name+" - "+Value);
											icoMap.put(Name, Value);
									}
									}
									
						// load Material Map
						//System.out.println("item = "+itemId);
						Map<String,String> MBOMMap = getMBOMMap(itemRev);
						String code = itemRev.getItem().getTCProperty("item_id").getStringValue();

						//for(int i = 0 ; i < items.size() ; i++)
					    //{
							//System.out.println("Data : "+items.get(i));	
							//String code = "DZ"+items.get(i);
							//if
						//for(String s : items){
							//System.out.println("String product : "+s);
							//String code = s;
						//}
					    //}
						String edition = itemRev.getTCProperty("item_revision_id").getStringValue();
						String Usage = item.getTCProperty("object_name").getStringValue();
						String Curing_Condition = (String) icoMap.get("Curing Condition");
						String Hardness = (String) icoMap.get("Hardness");
						String Mod_10 = (String) icoMap.get("Modulus 10");
						String Mod_100 = (String) icoMap.get("Modulus 100");
						String Mod_300 = (String) icoMap.get("Modulus 300");
						String Tensile_Strength = (String) icoMap.get("Tensile Strength");
						String Eb = (String) icoMap.get("Eb");
						String SpGr = (String) icoMap.get("Specific Gravity");
						String NRAC = (String)MBOMMap.get("NRAC");
						//System.out.println("NRAC "+NRAC);
						String NRAA = (String)MBOMMap.get("NRAA");
						String NRAB = (String)MBOMMap.get("NRAB");           
						String NRAI = (String)MBOMMap.get("NRAI");
						String NRAM = (String)MBOMMap.get("NRAM");
						String NRAL = (String)MBOMMap.get("NRAL");
						String NRAH = (String)MBOMMap.get("NRAH");
						String NRAK = (String)MBOMMap.get("NRAK");
						String HRDG = (String)MBOMMap.get("HRDG");
						String BRDC = (String)MBOMMap.get("BRDC");
						String BRDD = (String)MBOMMap.get("BRDD");
						String BRDI = (String)MBOMMap.get("BRDI");
						String BRDE = (String)MBOMMap.get("BRDE");
						String SBDA = (String)MBOMMap.get("SBDA");
						String SBEA = (String)MBOMMap.get("SBEA");
						String SBEF = (String)MBOMMap.get("SBEF");
						String SBEB = (String)MBOMMap.get("SBEB");
						String SBEG = (String)MBOMMap.get("SBEG");
						String SBDB = (String)MBOMMap.get("SBDB");
						String SBDE = (String)MBOMMap.get("SBDE");
						String SBEQ = (String)MBOMMap.get("SBEQ");
						String SBET = (String)MBOMMap.get("SBET");
						String HRDF = (String)MBOMMap.get("HRDF");
						String EPDJ = (String)MBOMMap.get("EPDJ");
						String SBED = (String)MBOMMap.get("SBED");
						String SBEH = (String)MBOMMap.get("SBEH");
						String SBEE = (String)MBOMMap.get("SBEE");
						String SBEV = (String)MBOMMap.get("SBEV");
						String SBER = (String)MBOMMap.get("SBER");
						String SBEK = (String)MBOMMap.get("SBEK");
						String SBEX = (String)MBOMMap.get("SBEX");
						String CBAR = (String)MBOMMap.get("CBAR");
						String CBAA = (String)MBOMMap.get("CBAA");
						String CBAM = (String)MBOMMap.get("CBAM");
						String CBAB = (String)MBOMMap.get("CBAB");
						String CBAC = (String)MBOMMap.get("CBAC");
						String CBAN = (String)MBOMMap.get("CBAN");
						String CBAF = (String)MBOMMap.get("CBAF");
						String PEGA = (String)MBOMMap.get("PEGA");
						String CWEI = (String)MBOMMap.get("CWEI");
						String CWEH = (String)MBOMMap.get("CWEH");
						String CBAP = (String)MBOMMap.get("CBAP");
						String CWEJ = (String)MBOMMap.get("CWEJ");
						String CWEC = (String)MBOMMap.get("CWEC");
						String CWEM = (String)MBOMMap.get("CWEM");
						String CWES = (String)MBOMMap.get("CWES");
						String CBCD = (String)MBOMMap.get("CBCD");
						String CWEO = (String)MBOMMap.get("CWEO");
						String CWEE = (String)MBOMMap.get("CWEE");
						String ACAA = (String)MBOMMap.get("ACAA");
						String ACAC = (String)MBOMMap.get("ACAC");
						String REHD = (String)MBOMMap.get("REHD");
						String ACAE = (String)MBOMMap.get("ACAE");
						String ANEA = (String)MBOMMap.get("ANEA");
						String ANEK = (String)MBOMMap.get("ANEK");
						String ANEB = (String)MBOMMap.get("ANEB");
						String ANEP = (String)MBOMMap.get("ANEP");
						String ANEE = (String)MBOMMap.get("ANEE");
						String ANEJ = (String)MBOMMap.get("ANEJ");
						String ANEM = (String)MBOMMap.get("ANEM");
						String ANEF = (String)MBOMMap.get("ANEF");
						String ANEN = (String)MBOMMap.get("ANEN");
						String TAFN = (String)MBOMMap.get("TAFN");
						String MILB = (String)MBOMMap.get("MILB");
						String MILA = (String)MBOMMap.get("MILA");
						String MILX = (String)MBOMMap.get("MILX");
						String MILK = (String)MBOMMap.get("MILK");
						String PEGB = (String)MBOMMap.get("PEGB");
						String MIKA = (String)MBOMMap.get("MIKA");
						String MILW = (String)MBOMMap.get("MILW");
						String MILM = (String)MBOMMap.get("MILM");
						String MILY = (String)MBOMMap.get("MILY");
						String MILS = (String)MBOMMap.get("MILS");
						String MIKN = (String)MBOMMap.get("MIKN");
						String MILP = (String)MBOMMap.get("MILP");
						String MIKP = (String)MBOMMap.get("MIKP");
						String MILQ = (String)MBOMMap.get("MILQ");
						String TAFX = (String)MBOMMap.get("TAFX");
						String LOBA = (String)MBOMMap.get("LOBA");
						String SBFA = (String)MBOMMap.get("SBFA");
						String LOAF = (String)MBOMMap.get("LOAF");
						String LOHA = (String)MBOMMap.get("LOHA");
						String TAFB = (String)MBOMMap.get("TAFB");
						String TAFU = (String)MBOMMap.get("TAFU");
						String TAFC = (String)MBOMMap.get("TAFC");
						String TAFA = (String)MBOMMap.get("TAFA");
						String TAFY = (String)MBOMMap.get("TAFY");
						String TAFQ = (String)MBOMMap.get("TAFQ");
						String TAFR = (String)MBOMMap.get("TAFR");
						String MILD = (String)MBOMMap.get("MILD");
						String COKC = (String)MBOMMap.get("COKC");
						String ANEG = (String)MBOMMap.get("ANEG");
						String CABC = (String)MBOMMap.get("CABC");
						String CABA = (String)MBOMMap.get("CABA");
						String ALCU = (String)MBOMMap.get("ALCU");
						String ALCE = (String)MBOMMap.get("ALCE");
						String MIKB = (String)MBOMMap.get("MIKB");
						String ALCA = (String)MBOMMap.get("ALCA");
						String ALCQ = (String)MBOMMap.get("ALCQ");
						String ALCD = (String)MBOMMap.get("ALCD");
						String ALCR = (String)MBOMMap.get("ALCR");
						String ALCX = (String)MBOMMap.get("ALCX");
						String ALCC = (String)MBOMMap.get("ALCC");
						String ALCW = (String)MBOMMap.get("ALCW");
						String ALCH = (String)MBOMMap.get("ALCH");
						String REHA = (String)MBOMMap.get("REHA");
						String TAGD = (String)MBOMMap.get("TAGD");
						String TAGE = (String)MBOMMap.get("TAGE");
						String LOAK = (String)MBOMMap.get("LOAK");
						String ALCK = (String)MBOMMap.get("ALCK");
						String ALCN = (String)MBOMMap.get("ALCN");
						String SNSB = (String)MBOMMap.get("SNSB");
						String SNSA = (String)MBOMMap.get("SNSA");
						String SNSE = (String)MBOMMap.get("SNSE");
						String MDZ141R = (String)MBOMMap.get("MDZ141R");
						String MDZ128R = (String)MBOMMap.get("MDZ128R");
						String MDZ161R = (String)MBOMMap.get("MDZ161R");
						String MDZ183R = (String)MBOMMap.get("MDZ183R");
						String MDZ254R = (String)MBOMMap.get("MDZ254R");
						String MDZ256R = (String)MBOMMap.get("MDZ256R");
						String MDZ039R = (String)MBOMMap.get("MDZ039R");
						String MDZ140R = (String)MBOMMap.get("MDZ140R");
						Double AMOUNT_Val = convert(NRAC)+convert(NRAA)+convert(NRAB)+convert(NRAI)+convert(NRAM)+convert(NRAL)+convert(NRAH)
						+convert(NRAK)+convert(HRDG)+convert(BRDC)+convert(BRDD)+convert(BRDI)+convert(BRDE)+convert(SBDA)+convert(SBEA)
						+convert(SBEF)+convert(SBEB)+convert(SBEG)+convert(SBDB)+convert(SBDE)+convert(SBEQ)+convert(SBET)+convert(HRDF)
						+convert(EPDJ)+convert(SBED)+convert(SBEH)+convert(SBEE)+convert(SBEV)+convert(SBER)+convert(SBEK)+convert(SBEX)
						+convert(CBAR)+convert(CBAA)+convert(CBAM)+convert(CBAB)+convert(CBAC)+convert(CBAN)+convert(CBAF)+convert(PEGA)
						+convert(CWEI)+convert(CWEH)+convert(CBAP)+convert(CWEJ)+convert(CWEC)+convert(CWEM)+convert(CWES)+convert(CBCD)
						+convert(CWEO)+convert(CWEE)+convert(ACAA)+convert(ACAC)+convert(REHD)+convert(ACAE)+convert(ANEA)+convert(ANEK)
						+convert(ANEB)+convert(ANEP)+convert(ANEE)+convert(ANEJ)+convert(ANEM)+convert(ANEF)+convert(ANEN)+convert(TAFN)
						+convert(MILB)+convert(MILA)+convert(MILX)+convert(MILK)+convert(PEGB)+convert(MIKA)+convert(MILW)+convert(MILM)
						+convert(MILY)+convert(MILS)+convert(MIKN)+convert(MILP)+convert(MIKP)+convert(MILQ)+convert(TAFX)+convert(LOBA)
						+convert(SBFA)+convert(LOAF)+convert(LOHA)+convert(TAFB)+convert(TAFU)+convert(TAFC)+convert(TAFA)+convert(TAFY)
						+convert(TAFQ)+convert(TAFR)+convert(MILD)+convert(COKC)+convert(ANEG)+convert(CABC)+convert(CABA)+convert(ALCU)
						+convert(ALCE)+convert(MIKB)+convert(ALCA)+convert(ALCQ)+convert(ALCD)+convert(ALCR)+convert(ALCX)+convert(ALCC)
						+convert(ALCW)+convert(ALCH)+convert(REHA)+convert(TAGD)+convert(TAGE)+convert(LOAK)+convert(ALCK)+convert(ALCN)
						+convert(SNSB)+convert(SNSA)+convert(SNSE)+convert(MDZ141R)+convert(MDZ128R)+convert(MDZ161R)+convert(MDZ183R)+convert(MDZ254R)
						+convert(MDZ256R)+convert(MDZ039R)+convert(MDZ140R);
						String amount = df.format(AMOUNT_Val);
						amount = isTrim(amount);
						
						/* ==============================================================
						 * MASTERLIST
						 * ==============================================================*/
						
						//Sources Sheet 1
						int h = 1;
						sheet1.addCell(new Label(h, row1, code, fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, edition, fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, dformat.format(issued_date), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, dformat.format(mod_date), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(Usage), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(Curing_Condition), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(Hardness), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(Mod_10), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(Mod_100), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(Mod_300), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(Tensile_Strength), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(Eb), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(SpGr), fContent));
						
						h+=3;
						sheet1.addCell(new Label(h, row1, edition, fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, dformat.format(mod_date), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, code, fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull("PHR"), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(NRAC), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(NRAA), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(NRAB), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(NRAM), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(NRAL), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(NRAH), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(NRAK), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(HRDG), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(BRDC), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(BRDD), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(BRDI), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(BRDE), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(SBDA), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(SBEA), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(SBEF), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(SBEB), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(SBEG), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(SBDB), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(SBDE), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(SBEQ), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(SBET), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(HRDF), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(EPDJ), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(SBED), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(SBEH), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(SBEE), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(SBEV), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(SBER), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(SBEK), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(SBEX), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(CBAR), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(CBAA), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(CBAM), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(CBAB), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(CBAC), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(CBAN), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(CBAF), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(PEGA), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(CWEI), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(CWEH), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(CBAP), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(CWEJ), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(CWEC), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(CWEM), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(CWES), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(CBCD), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(CWEO), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(ACAA), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(ACAC), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(REHD), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(ACAE), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(ANEA), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(ANEK), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(ANEB), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(ANEP), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(ANEE), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(ANEJ), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(ANEM), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(ANEF), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(ANEN), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(TAFN), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(TAGD), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(TAGE), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(MILB), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(MILA), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(MILX), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(MILK), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(PEGB), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(MIKA), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(MILW), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(TAFQ), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(MILM), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(MILY), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(TAFX), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(TAFR), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(MIKP), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(LOBA), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(LOAK), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(LOAF), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(TAFB), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(TAFU), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(TAFC), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(TAFA), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(TAFY), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(MILD), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(MILP), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(MILS), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(MIKN), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(COKC), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(ANEG), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(CABC), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(CABA), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(ALCU), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(ALCE), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(ALCK), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(ALCN), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(MIKB), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(ALCA), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(ALCQ), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(ALCD), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(ALCR), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(ALCX), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(MILQ), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(ALCC), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(ALCW), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(ALCH), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(REHA), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(MDZ141R), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(MDZ128R), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(MDZ161R), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(MDZ183R), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(MDZ254R), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(MDZ256R), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(MDZ039R), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(MDZ140R), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(SNSB), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(SNSA), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(SNSE), fContent));
						
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(amount), fContent));
						h+=1;
						sheet1.addCell(new Label(h, row1, isNull(release), fContent));
						 
						row1 ++;
					    //}
						
						
					}
					}		
					}
					for (int a = 5; a < sheet1.getRows(); a++){
						for(int col = 1; col < sheet1.getColumns(); col++){
							Comps_KTE2.add(sheet1.getCell(col, a).getContents());
						}
						listKTE2.add(Comps_KTE2);
						Comps_KTE2 = new ArrayList<String>();
						//Cell cell1 = sheet1.getCell(1, a);
						//Cell cell2 = sheet1.getCell(2, a);
						//jsonContent.put("rev", cell2.getContents());
						//jsonObject.put(cell1.getContents(), jsonContent);
					}
					//System.out.println("Product --> "+listKTE2);
					Collections.sort(items);
					System.out.println("items --> "+items);
					int nextRow1 = 5;
					for(int i = 0 ; i < items.size() ; i++)
				    {
						//System.out.println("String --> "+items.get(i));
						for(int j = 0 ; j < listKTE2.size() ; j++)
						{
							//System.out.println("Product --> "+listKTE2.get(j));
							//System.out.println("Product --> "+listKTE2.get(j).get(0));
							if(listKTE2.get(j).get(0).equalsIgnoreCase(items.get(i))){
								//System.out.println("String --> "+items.get(i));
								//System.out.println("Product --> "+listKTE2.get(j).get(0));
								
								int nextCell = 1;
								for(String s : listKTE2.get(j)){
									//System.out.println("Set in column "+nextCell+" and row "+nextRow1+" is "+s);
									sheet1.addCell(new Label(nextCell, nextRow1, s, fContent));
									nextCell++;
								}
									//System.out.println("Set "+a+" : "+data2.get(a+2));
								nextRow1++;
							}
							
						}
						
				    }
					
					CellView hidden = new CellView();
					hidden.setHidden(true);
					setAutoWidth(sheet1);
					sheet1.getSettings().setVerticalFreeze(5);
					sheet1.getSettings().setHorizontalFreeze(2);
					sheet1.setColumnView(139, hidden);
					wb.write();
					wb.close();
					String[] cmd = new String[] { "cmd.exe", "/c", excelFile.getCanonicalPath() };
					Runtime.getRuntime().exec(cmd);
					return;
					
				} catch (FileNotFoundException e) {
					e.printStackTrace();
				} catch (IOException e) {
					e.printStackTrace();
				} catch (TCException e) {
					e.printStackTrace();
				} catch (Exception e) {
					e.printStackTrace();
				}finally {
					if (dialog != null) 
					{
						dialog.setVisible(false);
					}
					((TCSession) app.getSession()).setReadyStatus();
					long elapsedTime = System.currentTimeMillis()-startTime;
					System.out.println("All Done in: "+MyTools.timeMilliSecondToHMS(elapsedTime));
					//return;
				}   
			}
		});
		return null;
	}
	
	public int nChinese(String str) {
		String regEx = "[\u4e00-\u9fa5]";
		int clen = str.replaceAll(regEx, "-,").split(",").length;
		int elen = str.replaceAll(regEx, "").length();
		return Integer.valueOf(elen + clen * 2);
	}
	
	private String isNull(String str){
		
		if(str == null|| str.equals("") || str.equals(null)|| str.equals("0") ){
			str = "-";
		}
		/*else if(str.startsWith("0")){
			str = str.replaceFirst("0", ""); 
		}*/
		return str;
	}
	
	private String isTrim(String str){
		
		str = str.replaceAll("0+$", "");
		str = str.replaceAll("\\.$", "");
		return str;
	}
	
	public double convert(String str){
		double result = 0.0;
		
		if(str == null){
			return result;
		}
		
		try{
			return Double.parseDouble(str);
		}catch(NumberFormatException e){
			return result;
		}
	}
	
	public Map<String, String> getMBOMMap(TCComponentItemRevision itemRev) throws Exception {
		System.out.println("item = "+itemRev);
		//Get MBOM
		HashMap<String, String> bomMap = new HashMap<String, String>();
		Map<String,String> allMap	= new HashMap<String,String>(); 
		ArrayList<String> list = new ArrayList<String>();
		TCComponent[] MBOMComps = itemRev.getRelatedComponents("structure_revisions");
		for(int y = 0 ; y < MBOMComps.length; y++){
			//System.out.println("MBOM - "+MBOMComps[y]);
			TCComponent Component = MBOMComps[y];
			String name = Component.getTCProperty("object_name").getStringValue();
			if(name.contains("BasicCompound")){
				
				TCComponentBOMViewRevision mbomViewRev = null;
				mbomViewRev = (TCComponentBOMViewRevision) Component;
			//	System.out.println("MBOM - "+mbomViewRev);
				TCTypeService typeService = session.getTypeService();
				TCComponentBOMWindowType winType = (TCComponentBOMWindowType) typeService.getTypeComponent("BOMWindow");
				TCComponentBOMWindow bomWin = winType.create(null);
				TCComponentBOMLine topLine = bomWin.setWindowTopLine(null, (TCComponentItemRevision) itemRev, null, mbomViewRev);
				
				AIFComponentContext[] aifComponentContexts= topLine.getChildren();
			       if(aifComponentContexts==null||aifComponentContexts.length==0)return allMap;
			       
				   
				   for(int i = 0 ; i < aifComponentContexts.length ; i++)
			       {
			    	   TCComponentBOMLine bomLine = (TCComponentBOMLine) aifComponentContexts[i].getComponent();
			    	   String id = bomLine.getItem().getStringProperty("item_id");
			    	   String val = bomLine.getTCProperty("Comp_deal").getStringValue();
			    	   String bl = bomLine.getTCProperty("bl_indented_title").getStringValue();
			    	   //System.out.println("id MBOM - "+id+" - "+val);
			    	   //System.out.println(id+" - "+val);
			    	   bomMap.put(id, val);
			    	   list.add(id);
			    	   for(String key: Constanta.mbomID){
			    		//System.out.println(key);
			   			if (list.contains(key)){	
			   				//System.out.println(key+" exist");
			   				allMap.put(id, val);
			   			}else{
			   				//System.out.println(key+" doesn't exist");
			   				allMap.put(key, "0");
			   			}
			   			//System.out.println(key+" - "+val);
			   			}
			    	   
			       }
			}
		}
		return allMap;
	};
	
	private TCComponentItemRevision getLatestReleasedRevision(TCComponentItem item)throws TCException
    {
       TCComponentItemRevision[] revisions = item.getReleasedItemRevisions();
       if(revisions == null || revisions.length < 1)
           return null;
       
       TCComponentItemRevision latestReleasedRev = null;
       
       for(int i = 0 ; i < revisions.length; i++)
       {
           TCComponent[] releaseList = revisions[i].getRelatedComponents("release_status_list");
           if(releaseList == null || releaseList.length < 1)
              continue;
           
           boolean isInvalid = false;
           boolean isReleased = false;
           for(int k = 0 ; k < releaseList.length; k++)
           {
              TCComponentReleaseStatus status = (TCComponentReleaseStatus)releaseList[k];
              String statusName = status.getTCProperty("name").getStringValue();
              if(statusName.equalsIgnoreCase("Invalid"))
                  isInvalid = true;
              else if(statusName.equalsIgnoreCase("Released"))
                  isReleased = true;
           }      
           
           if(isInvalid || !isReleased)
              continue;
           
           if(latestReleasedRev == null)
              latestReleasedRev = revisions[i];
           else
           {
              Date release_date = revisions[i].getTCProperty("date_released").getDateValue();
              Date release_date0 = latestReleasedRev.getTCProperty("date_released").getDateValue();
              if(release_date.after(release_date0))
                  latestReleasedRev = revisions[i];
           }
       }
       
       return latestReleasedRev;
    }
}