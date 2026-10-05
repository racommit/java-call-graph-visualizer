package com.ptgt.masterListApp;

import java.util.ArrayList;
import java.util.List;

import javax.swing.JOptionPane;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.commands.ExecutionException;

import com.teamcenter.rac.aif.AbstractAIFOperation;
import com.teamcenter.rac.aif.AbstractAIFUIApplication;
import com.teamcenter.rac.aif.kernel.InterfaceAIFComponent;
import com.teamcenter.rac.aifrcp.AIFUtility;
import com.teamcenter.rac.kernel.TCComponentItem;
import com.teamcenter.rac.kernel.TCComponentItemRevision;
import com.teamcenter.rac.kernel.TCSession;

import com.ptgt.masterListMaster.MasterListAction;
import com.ptgt.masterListMaster.MasterListTechDocAction;
import com.ptgt.masterListMaster.SheetData;
import com.ptgt.masterListMaster.SheetTemplate;
import com.ptgt.masterListMaster.TechDocLocation;

import com.ptgt.excelDriver.ExcelWriterDriver;
//import com.ptgt.excelDriver.MyJxlExcel;
import com.ptgt.excelDriver.PoiExcelWriter;
import com.ptgt.userTools.CommonTools;
import com.ptgt.userTools.TCTools;


public class MasterListWithSelectionApp extends AbstractHandler{
	
	//final String CLASSIFICATION_APP_ID = "com.teamcenter.rac.classification.icm.ICMApplication";
	AbstractAIFUIApplication app;
	TCSession  session;
	
	final String[] groupNames  	= {	
			"MASTER SPEC.PCR Technical.Production Technology Department.Tangerang Plant",
			//"LTR And SUV.PCR.PTGT Research And Dev Center",
			//"UHP.PCR.PTGT Research And Dev Center",
			//"ENTRY And LUXURY.PCR.PTGT Research And Dev Center",
			//"MNA And PRIVATE BRAND.PCR.PTGT Research And Dev Center",
	};
	
	long startTime;

	@Override
	public Object execute(ExecutionEvent arg0) throws ExecutionException {
		
		app = AIFUtility.getCurrentApplication();
		session = (TCSession)app.getSession();	
																				
		//TCSession tcSession = RACUIUtil.getTCSession();
		//tcSession.queueOperation(new AbstractAIFOperation(){
		session.queueOperation(new AbstractAIFOperation(){			
			public void executeOperation() throws Exception{
				
				session.enableBypass(true);

				InterfaceAIFComponent[] selectComps = app.getTargetComponents();

				TCComponentItem product = null;
				TCComponentItemRevision productRevision = null;			

				for (int n = 0; n < selectComps.length; n++) {

					System.out.println("select item -"+(n+1)+" type: "+selectComps[n].getType());

					if (selectComps[n].getType().equals("Product")) {
						product = (TCComponentItem) selectComps[n];
						productRevision = TCTools.getLatestReleasedRevision(product);
					} else if (selectComps[n].getType().equals("ProductRevision")) {
						product = ((TCComponentItemRevision) selectComps[n]).getItem();
						productRevision = (TCComponentItemRevision) selectComps[n];
					} 

					if(productRevision != null) break;
				}					

				
				try{

					ExcelWriterDriver xlsObj = new PoiExcelWriter();
					
					if(productRevision != null){

						int answer = JOptionPane.showConfirmDialog(null, "Get Data of "+productRevision.toString()+"?", "Message",JOptionPane.YES_NO_OPTION,JOptionPane.QUESTION_MESSAGE);
						if( answer != JOptionPane.YES_OPTION)
							return;
						
						createOneProduct(productRevision, xlsObj);

					}else{
						
						//if not dba, only templating method
						String group = session.getCurrentGroup().getFullName();
						if (!(group.indexOf("dba") != -1)){ 
							
							startTime = System.currentTimeMillis();
							createAllProductsUsingTemplate(xlsObj);
							getExecutionTime();
							
							return;
						}			
						
						//create dialog
						String selection1 = "Templating";
						String selection2 = "Generator";
						
						OptionDialog myDialog = new OptionDialog();

		        myDialog.setDialogTitle("Master-list (T) Product Extraction");
		        myDialog.setQuestionString("Select the creation method below");

		        myDialog.setSelection1Name(selection1);
		        myDialog.setSelection2Name(selection2);

		        //wait until user selects the method
		        myDialog.display();						
						
						if(myDialog.getSelected() == null)
							return;
						
						startTime = System.currentTimeMillis();
						
						if(myDialog.getSelected().equalsIgnoreCase(selection1)){//templating method
							createAllProductsUsingTemplate(xlsObj);
							
						}else{//generator method
							generateAllProducts(xlsObj);
						}
						
						getExecutionTime();
					}

				}catch (Exception e){										
					System.out.println("ERROR x1: "+e.getMessage());
					e.printStackTrace();
				}		

				return;											
			}
						
		});
		
		return null;
	}
	
	
	private void getExecutionTime(){
		long elapsedTime = System.currentTimeMillis() - startTime;
		System.out.println("Done in: "+CommonTools.timeMilliSecondToHMS(elapsedTime));		
	}
	
	private void createOneProduct(TCComponentItemRevision productRevision, ExcelWriterDriver xlsObj) throws Exception{
		
		System.out.println("Running MasterListWithSelectionApp#createOneProduct");
		
		//set sheets layout
		List<SheetTemplate> templates = new ArrayList<SheetTemplate>();		
		templates.add(new LayoutSheet1("Data",4,1));	
		
		MasterListAction masterListObj = new MasterListAction(productRevision);;
		
		masterListObj.setExcelDriver(xlsObj);

		//setting
		masterListObj.setDirectoryOutput(Constants.report_directory_output);
		masterListObj.setFilename(Constants.report_name);
		masterListObj.setReportDecimalDigit(Constants.report_decimal_digit);
		masterListObj.setFillEmptyStringBy(Constants.default_empty_value);
		masterListObj.setDefaultHeaderColour(Constants.report_header_color);

		//by default progressbar is on
		//masterListObj.setProgressbarState(false);

		//set template data
		masterListObj.setTemplates(templates);
		
		//no data limitation for one product
		//masterListObj.setDataLimit(Constants.data_limitation); 

		//create report
		masterListObj.execute();
		
	}
	
	private void generateAllProducts(ExcelWriterDriver xlsObj) throws Exception{
		
		System.out.println("Running MasterListWithSelectionApp#generateAllProducts");
		
		//set sheets layout
		List<SheetTemplate> templates = new ArrayList<SheetTemplate>();	
		templates.add(new LayoutSheet1("Data",4,1).setFreezingRow(5));	
		
		MasterListAction masterListObj = new MasterListAction(groupNames); //.setDataLimit(20);
				
		masterListObj.setExcelDriver(xlsObj);

		//setting
		masterListObj.setDirectoryOutput(Constants.report_directory_output);
		masterListObj.setFilename(Constants.report_name);
		masterListObj.setReportDecimalDigit(Constants.report_decimal_digit);
		masterListObj.setFillEmptyStringBy(Constants.default_empty_value);
		masterListObj.setDefaultHeaderColour(Constants.report_header_color);

		//by default progressbar is on
		//masterListObj.setProgressbarState(false);

		//set template data
		masterListObj.setTemplates(templates);
		
		//method only available in testing only
		//masterListObj.setDataLimit(Constants.data_limitation); 

		//create report
		masterListObj.execute();
	}
	
	private void createAllProductsUsingTemplate(ExcelWriterDriver xlsObj) throws Exception{
		
		System.out.println("Running MasterListWithSelectionApp#createAllProductsUsingTemplate");
		
		// set sheets layout
		List<SheetTemplate> templates = new ArrayList<SheetTemplate>();
		List<SheetData> techDocSheetSetting = new ArrayList<SheetData>();
		
		templates.add(new LayoutSheet1("Data", 4, 1).setFreezingRow(5));
		
		SheetData sheet1 = new SheetData();
		
		//param: dev_stage_index and tire_code_index will be updated inside MasterListTechDocAction
		//these two parameters need layout defined in templates
		sheet1.sheet_index = 0;
		sheet1.cut_row_from = 4;
		sheet1.starting_row = 6; 
		
		techDocSheetSetting.add(sheet1);
		
		TechDocLocation techDocLoc = new TechDocLocation();
		
		techDocLoc.folderName = "Masterlist";
		techDocLoc.folderType = "ClassificationFolder"; 
		techDocLoc.templateName = "MasterlistAllProducts"; 
		techDocLoc.templateType = "TechDoc";
		
		MasterListTechDocAction masterListObj = new MasterListTechDocAction(groupNames);
		
		masterListObj.setExcelDriver(xlsObj);

		//output setting
		masterListObj.setDirectoryOutput(Constants.report_directory_output);
		masterListObj.setFilename(Constants.report_name); //"Dev_Masterlist_T_Products_" + Date, def: "Masterlist_" + Date
		masterListObj.setReportDecimalDigit(Constants.report_decimal_digit);
		masterListObj.setFillEmptyStringBy(Constants.default_empty_value);
		masterListObj.setDefaultHeaderColour(Constants.report_header_color);
		
		//set techdoc reference (location of techDoc)
		masterListObj.setTechDocLocation(techDocLoc);
		
		//set setting for each sheet
		masterListObj.setTechDocSheetSetting(techDocSheetSetting);
		
		// set template data
		masterListObj.setTemplates(templates);
		
		//for testing purpose
		masterListObj.setQueryBackDate(Constants.query_backdate_for_templating); //default: 5 days 
	 	
		//method only available in testing only
		//masterListObj.setDataLimit(Constants.data_limitation); 
		
		// by default progressbar is on
		// masterListObj.setProgressbarState(false);

		// create report
		masterListObj.execute();
	}
}

