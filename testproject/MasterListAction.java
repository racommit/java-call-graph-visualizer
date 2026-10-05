package com.ptgt.masterListMaster;

import java.awt.Frame;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.URI;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.apache.commons.lang.ArrayUtils;

import net.sf.json.JSONArray;
import net.sf.json.JSONObject;


import com.teamcenter.rac.aif.AbstractAIFUIApplication;
import com.teamcenter.rac.aifrcp.AIFUtility;
import com.teamcenter.rac.kernel.TCComponent;
import com.teamcenter.rac.kernel.TCComponentDataset;
import com.teamcenter.rac.kernel.TCComponentItem;
import com.teamcenter.rac.kernel.TCComponentItemRevision;
import com.teamcenter.rac.kernel.TCComponentQuery;
import com.teamcenter.rac.kernel.TCComponentQueryType;
import com.teamcenter.rac.kernel.TCException;
import com.teamcenter.rac.kernel.TCQueryClause;
import com.teamcenter.rac.kernel.TCSession;

import com.ibm.icu.text.SimpleDateFormat;

import com.ptgt.masterListMaster.utils.Constants;
import com.ptgt.masterListMaster.utils.Tools;
import com.ptgt.masterListMaster.utils.WaitingDialog;
import com.ptgt.excelDriver.ExcelWriterDriver;
import com.ptgt.userTools.CommonTools;
import com.ptgt.userTools.TCTools;


public class MasterListAction {
	
	AbstractAIFUIApplication app;
	TCSession  session;	
	
	public String[] groupNames;

	//for single item selection
	private TCComponentItemRevision productRevision = null;
	
	private List<SheetTemplate> templates = new ArrayList<SheetTemplate>();
	
	//keys for data bundle
	private String mainData = "mainData";
	private String treadData = "treadData";
	private String sidewallData = "sidewallData";
	
	private Pattern regExp1 = Pattern.compile("([a-zA-z]+)");
	private Pattern regExp2 = Pattern.compile("([a-zA-z]{1,3}\\d{2,3})");
	
	private boolean debug = false;
	
	private boolean isHyperlinkDataRequired = false;
	
	private int limitBy = 0;	
	private boolean isLimiterSet = false;
	private int limitCounter = 0;
	
	private String defaultHeaderColour = "WHITE";
	
	private String defaultFillInEmptyStringBy = "-";
	
	private String default_zero = "0.00000000000000";
	
	//poiExcel and jxlExcel have their default decimal digit = 2
	private int reportDecimalDigit = 2;
	
	private ExcelWriterDriver xlsObj = null;
		
	//default filename
	private String filename = "Masterlist_" + (new SimpleDateFormat("yyMMdd-HHmmss")).format(new Date()) + ".xlsx";
	
	//default output directory
	private String directory_output = System.getenv("TEMP"); //System.getProperty("java.io.tmpdir"), System.getProperty("user.dir")
	
	private URI directoryOutputUri = null;
	
	private boolean isProgressbarOn = true;
	
	
	public void setFillEmptyStringBy(String val){
		this.defaultFillInEmptyStringBy = val;
	}
	
	
	public void setExcelDriver(ExcelWriterDriver xlsDriver){
		this.xlsObj = xlsDriver;
	}
	
	public void setDefaultHeaderColour(String colour){
		this.defaultHeaderColour = colour;
	}
	
	
	public MasterListAction setFilename(String filename){
		this.filename = filename;
		return this;
	}
	
	public void setDirectoryOutput(String dirname){
		
		this.directory_output = dirname;
		
		justifyDirectoryOutput();		
	}	
	
	public void setReportDecimalDigit(int digit){
		
		this.reportDecimalDigit = digit;		
	}		
	
	public URI getDirectoryOutputUri(){
		if(directoryOutputUri == null)
			directoryOutputUri = new File(directory_output).toURI();
			
		return directoryOutputUri;
	}	
		
	
	public MasterListAction setDebug(){
		debug = true;
		return this;
	}	
		
	public MasterListAction setDataLimit(int n){
		
		isLimiterSet = true;		
		limitBy = n;
		
		return this;
	}
	
	public void setTemplates(List<SheetTemplate> templates){
		this.templates = templates;
	}	
	
	public void setProgressbarState(boolean state){
		this.isProgressbarOn = state;
	}
	
	public MasterListAction(String[] groupNames){
		
		app = AIFUtility.getCurrentApplication();
		session = (TCSession)app.getSession();		
				
		this.groupNames = groupNames;		
	}
	
	
	public MasterListAction(TCComponentItemRevision productRevision){
		
		app = AIFUtility.getCurrentApplication();
		session = (TCSession)app.getSession();		
				
		this.productRevision = productRevision;		
	}	
	
	public void execute() throws Exception{
		
		if(templates.isEmpty()){
			System.out.println("EXECUTION FAILED: no template has been defined!");
			return;
		} 
		
		//Set the excel setting (here no sheet has been created)
		//MyJxlExcel xlsObj = createExcel(); 	 
		//MyPoiExcel xlsObj = createPoiExcel();
		
		xlsObj.setDecimalDigit(reportDecimalDigit);
		xlsObj.setFilename(filename);
		xlsObj.setDirectoryOutput(directory_output);		
		xlsObj.build();		
		
		//for the purpose of printing only
		for( SheetTemplate template: templates ){
			System.out.println("creating layout for sheet: "+template.getSheetname());						
			xlsObj.createSheet(template.getSheetname());
			
			template.create();		 
		}
				
	  //create report header		
		createReportHeader();
			
		if(this.productRevision != null){
			
			((TCSession) session).setStatus("Write Data");
			
			//only one product revision
			//writingDataReportAndGetDatasetDataPerProduct(this.productRevision);	
			writingReport(this.productRevision);	
			
		}else{//all products 
			
			xlsObj.isCellWithBorder(false); //remove border per cell
			
			((TCSession) session).setStatus("Getting Latest Released Revision");
			
		  //get all products revision data 
			HashMap<String,ArrayList<TCComponentItemRevision>> productrevisions = getProductrevisions();				
			
			((TCSession) session).setStatus("Write Data");
			
			//last parameter show progressbar
			//writingDataReportAndGetDatasetDataAllProducts(productrevisions, true);	
			writingReport(productrevisions);	
			
			// too long to finish
			//[poi only] (sets border per column) (takes time to finish)
			//setColumnsBorder();		//ERROR: Attempting to write a row[5] in the range [0,3283] that is already written to disk	
		}			
		
		//setAllColumnWidthAuto(xlsObj);//take long time to finish, and the layout is not so good
		setAllLayoutsColumnWidth();
				
		//set status
		//((TCSession) session).setStatus("Ready");		
		
		xlsObj.save();		
		System.out.println("[done] check your result!");
		
		xlsObj.open();
	}	
	
		
	public void setHyperlinkDataRequired(boolean state) {
		this.isHyperlinkDataRequired = state;
	}

		
	//---------------- PRIVATE METHODS --------------------
	
	
	private HashMap<String,ArrayList<TCComponentItemRevision>> getProductrevisions() throws Exception{
		
		//get all data using query, here it includes suspended data, so after this we need to filter them
		final HashMap<String,TCComponent[]> tcComponents_in_all_groups = getAllReleasedItemRevisionInAllGroups(groupNames);
		//final HashMap<String,TCComponent[]> tcComponents_in_all_groups = getAllReleasedItemRevisionInAllGroupsUsingTimeConstraints(groupNames);
		
		if (tcComponents_in_all_groups == null){
			System.out.println("Getting all released item revision data: FAILED");
			return null;
		}		
		
		String strOut = "Query output initially (all item revision included): \n";						
		for(String key:tcComponents_in_all_groups.keySet()) strOut += "group: "+key+", length: "+tcComponents_in_all_groups.get(key).length+"\n";	
		System.out.println(strOut);			
		
		//((TCSession) session).setStatus("Getting Latest Released Revision");
		
		long startTime_function = System.nanoTime();													
		System.out.println("Getting latest item revision, please wait");		
		
		//get whole group data
		HashMap<String,ArrayList<TCComponentItemRevision>> productrevisions = getValidLatestItemRevisionInAllGroups(tcComponents_in_all_groups, true);
							
		long elapsedTime_function = System.nanoTime()-startTime_function; //in nanosecond													
		System.out.println("getLatestReleasedRevision elapsed time: "+CommonTools.timeMilliSecondToHMS(elapsedTime_function/1000000)); //input should be in milisecond
		
		strOut = "Query output after checking latest revision: \n";						
		int total_Nproduct	=	0;				
		for(String key:productrevisions.keySet()) {
				int groupSize = productrevisions.get(key).size();
				total_Nproduct += groupSize; //total data
				strOut += "[productrevisions]group: "+key+", length: "+groupSize+"\n";
		}	
		System.out.println(strOut);	
				
		return productrevisions;
	}
	
	
	//private void writingDataReportAndGetDatasetDataPerProduct(TCComponentItemRevision productRevision) throws Exception{
	private void writingReport(TCComponentItemRevision productRevision) throws Exception{
		
			//get AllMap only, exclude treadData and sidewallData
			Map<String,String> productData = getItemRevisionBundleData(productRevision).get(mainData);
			
			if(isHyperlinkDataRequired())
				getDatasetDataForItemRevision(productRevision, productData);	
			
			writeDataPerProduct(productData);	
		
	}
	
	
//	private void writingDataReport(	MyJxlExcel xlsObj,																	 
//									HashMap<String,ArrayList<TCComponentItemRevision>> groupedProductrevisions, 
//									boolean showProgressbar ) throws Exception{
//	private void writingDataReportAndGetDatasetDataAllProducts(	HashMap<String,ArrayList<TCComponentItemRevision>> groupedProductrevisions, 
//																boolean showProgressbar ) throws Exception{

	private void writingReport(HashMap<String,ArrayList<TCComponentItemRevision>> groupedProductrevisions) throws Exception{		

		int total_filtered_productrevisions = 0;

		WaitingDialog wDlg_writeMasterlist = null;
		if(this.isProgressbarOn){
			wDlg_writeMasterlist = new WaitingDialog(app.getDesktop().getFrame(), "Please wait, writing data","Progres: ");
			wDlg_writeMasterlist.showDialog();

			for(String key:groupedProductrevisions.keySet()) {
				int numberOfProductsPerGroup = groupedProductrevisions.get(key).size();
				total_filtered_productrevisions += numberOfProductsPerGroup; //total data						
			}						

		}	

		//data counter
		int data_counter = 0;

		//modified data per group
		for(String groupName: groupNames){
			if (groupedProductrevisions.containsKey(groupName)){

				System.out.println("Storing data for group "+groupName+" ...");

				//get the list from the map,  
				ArrayList<TCComponentItemRevision> productrevisions = groupedProductrevisions.get(groupName);


				for(int k=0;k<productrevisions.size();k++){

					try{							
						//writingDataReportAndGetDatasetDataPerProduct(productrevisions.get(k));
						writingReport(productrevisions.get(k));//here write data per product

					}catch(Exception e){
						String strOut = "Writing data for " + productrevisions.get(k).getTCProperty("item_id").getStringValue()+ " : FAILED";
						System.out.println(strOut);
						e.printStackTrace();
					}

					//--plot progressbar's progress--			
					wDlg_writeMasterlist.setProgress(data_counter++, total_filtered_productrevisions);							

				}

			}

		}


		if(this.isProgressbarOn)		
			wDlg_writeMasterlist.setVisible(false);

	}	
	
	
	private void justifyDirectoryOutput(){
		
		if (!directory_output.endsWith("\\"))
			directory_output = directory_output.concat("\\");		
	}
	
	
	private void getDatasetDataForItemRevision(TCComponentItemRevision itemRevision, Map<String,String> productData) throws Exception{	

		//return if no privilege
		if(! session.getTCAccessControlService().checkPrivilege(itemRevision, "WRITE")){
			System.out.println("NO WRITE Privilege for item: "+ itemRevision.getTCProperty("item_id").getStringValue() );
			return;			
		}		
		
		HashMap<String, TCComponentDataset> myDatasets = TCTools.getDatasets(itemRevision);
		
		String item_id = itemRevision.getTCProperty("item_id").getStringValue();
		
		if(myDatasets != null){
			
			boolean dirCreated = false;
			
			item_id = item_id.replaceAll("[\\[\\](){}]", ""); //remove (T) if exist
			
			String dev_stage = itemRevision.getTCProperty("item_revision_id").getStringValue();
			
			justifyDirectoryOutput();
			
			String dataFileDir = directory_output + item_id + "\\" + dev_stage + "\\" ;
			
			File dirOut = new File(dataFileDir);
			
			if(!dirOut.exists()){
				//System.out.println("Create directory ... ");
				dirCreated = dirOut.mkdirs(); //mkdir() will not work
			}else
				dirCreated = true;
						
			//System.out.println("dataFileDir: "+dataFileDir+", exist?: "+dirCreated);
			if(dirCreated){
				for(String key: myDatasets.keySet()){
					String filename = "";
					if(key.equalsIgnoreCase("masterspec")){
						filename = TCTools.getDataFromDataset(dataFileDir, new String[]{"excel"}, myDatasets.get(key));
						productData.put("hyperlink_masterspec", filename);
						//System.out.println("saving masterspec: "+filename);
					}
						
					if(key.equalsIgnoreCase("branding")){
						filename = TCTools.getDataFromDataset(dataFileDir, new String[]{"pdf","pdf_reference"}, myDatasets.get(key));									
						productData.put("hyperlink_branding", filename);
						//System.out.println("saving branding: "+filename);
					}
						
					if(key.equalsIgnoreCase("inmoldlayout")){
						filename = TCTools.getDataFromDataset(dataFileDir, new String[]{"pdf","pdf_reference"}, myDatasets.get(key));
						productData.put("hyperlink_inmold", filename);
						//System.out.println("saving inmold layout: "+filename);
					}								
				}										
			}
	 
		}else{
			System.out.println("dataset of " +item_id +" is null");	
		}
				
	}	
	
	
	//public void writeDataPerProduct(MyJxlExcel myXls, Map<String,String> mapData) throws Exception{
	private void writeDataPerProduct(Map<String,String> mapData) throws Exception{		
		
		//fill in data per product		
		for( SheetTemplate template: templates ){
			
		//if(template.getSheetname().contains("GT Method") && !mapData.get("owning_group").contains("MNA")) continue;
		//if(template.getSheetname().contains("Global Method") && mapData.get("owning_group").contains("MNA")) continue;
		
		if(template.getSheetname().contains("GT Method") && !mapData.get("item_id").toUpperCase().contains("M")) continue;
		if(template.getSheetname().contains("Global Method") && mapData.get("item_id").toUpperCase().contains("M")) continue;		
						
			for(int j=0;j<template.getDataSize();j++){
				String key4Map = template.excelColumn.get(j);
				String val     = defaultFillInEmptyStringBy;
								
				if(mapData.containsKey(key4Map)){		
					val		= mapData.get(key4Map).trim();
					
					if(CommonTools.isNumeric(val)){
						//if(val.equals(default_zero))  //to avoid default blank value in material distribution
						//	val = defaultFillInEmptyStringBy;
						
						if(Math.abs(Double.parseDouble(val))<0.001)
							val = "";
						
					}
																	
					if(CommonTools.isNullorEmpty(val)) val = defaultFillInEmptyStringBy; 
				}	
						
				//updateAndGetActiveRow() : +1 and get the result, so we do not need to manually update the active row 
				//myXls.fillCell(template.getSheetname(), template.startIndex_col+j, template.getActiveRow()+1, val)
				//getActiveColAndUpdate() = template.startIndex_col+j, as j starts from 0
				//myXls.fillCell(template.getSheetname(), template.getActiveColAndUpdate(), template.getActiveRow()+1, val);	
				
				if(key4Map.startsWith("hyperlink")){
					//split string: ex: hyperlink_masterspec -> [hyperlink, masterspec]
					String[] hyperlink_data = key4Map.split("_");			
					
					File f = new File(val);
					if(f.exists()){
													
						//System.out.println("file abs path: "+f.getAbsolutePath()+", relative path: "+getDirectoryOutputUri().relativize(f.toURI()));
												
						//relative wrt to the main excel file
						xlsObj.fillCellHyperlink(template.getSheetname(), 
																		template.getActiveRow()+1, 
																		template.getActiveCol(), 
																		hyperlink_data[1], 
																		getDirectoryOutputUri().relativize(f.toURI()).toString());
																	
						//fullpath URI
						//xlsObj.fillCellHyperlink(template.getSheetname(),template.getActiveRow()+1,template.getActiveCol(),hyperlink_data[1],f.toURI().toString());  
                						
					}else{
						xlsObj.fillCellWithString(template.getSheetname(), template.getActiveRow()+1, template.getActiveCol(), defaultFillInEmptyStringBy);
					}
											
				}else{
								
					//if you need to configure the digit you can use isValueNumeric state, for now we are goint to only use string
					//xlsObj.fillCellWithString(template.getSheetname(), template.getActiveRow()+1, template.getActiveCol(), val);
					xlsObj.fillCellAutomaticType(template.getSheetname(), template.getActiveRow()+1, template.getActiveCol(), val);
				}
						
				//update column index
				template.updateActiveColIndex(); //update col by +1								
			}
			
			template.updateActiveRowIndex(); //update row by +1
			template.resetActiveCol(); //reset column to be at the beginning 						
		}
				
	}	
	
	
	private Map<String, String> getItemRevisionData(TCComponentItemRevision productrevision) throws Exception{
		
		HashMap<String,String> allMap = new HashMap<String,String>();
		
		try{
						
			//get classification data
			Map<String,String> icoMap = TCTools.getICOMap(productrevision);
			
			allMap.putAll(icoMap);
			
			//get material distribution data, as the data is directly extracted from properties
			//therefore we can not do some process in between
			Map<String,String> matDistribMap = TCTools.getMatDistribMap(productrevision); 
			
			allMap.putAll(matDistribMap);
			
			//collect productrevision property data -----------
			for(String key: Constants.properties_keyList){
				try{
					String val = productrevision.getTCProperty(key).toString();
					allMap.put(key, val);
				}catch (Exception e){
					e.printStackTrace();
					System.out.println("[getItemRevisionMPCData]PROBLEMS seems occure when inputting KEY: "+key+" to allMap");
				}
			}			
			
		}catch(Exception e){
			e.printStackTrace();
		}
		
		//MODIFICATION
		
		//combine item id with revision
		String itemID_with_rev = "";
		if(allMap.containsKey("item_id"))
			itemID_with_rev = allMap.get("item_id").toString();
		if(allMap.containsKey("item_revision_id"))
			itemID_with_rev += "/"+allMap.get("item_revision_id").toString();
		
		allMap.put("itemID_with_rev", itemID_with_rev);		
		
		return allMap;
	}
	
	
	@SuppressWarnings("unchecked")
	private Map<String,Map<String,String>> getItemRevisionBundleData(TCComponentItemRevision itemRev) throws Exception{			
			 //NOTE
			 // catpartObj, selectedMainData are from global variable to this inner method
			 // to download catpart you need to be dba bypass!!			 
			
			Map<String,Map<String,String>> bundleAllMap = new HashMap<String,Map<String,String>>();
			
			Map<String,String> icoMap_sidewall 	= new HashMap<String,String>();
			Map<String,String> icoMap_tread = new HashMap<String,String>();			
			
			//Map<String,String> allMap = getItemRevisionMPCData(	itemRev, 
			//													Constants.matDistrib_keyList,
			//													Constants.properties_keyList,
			//													Constants.classification_keyList,
			//													Constants.extract_neededString);
			
			//get data of material distribution, classification, item properties (given list)
			Map<String, String> allMap = getItemRevisionData(itemRev);
						
			String itemId = allMap.get("item_id").toString();
			
			//get data of expert system
			List<TCComponentDataset> dss  = TCTools.getExpertRecordDatasets(itemRev);
			File[] expFiles = TCTools.getExpertRecordFile(dss); //close after read!											
			Object[] out = getExpertMapIncludeSidewallTread(expFiles);
			
			HashMap expSystemMap = (HashMap)out[0]; //all tire design A and B data
			HashMap<String, String> hmap_mbom = (HashMap<String, String>)out[1] ; 	  //sidewall, tread only
			ArrayList<ArrayList<String>> arr_unitWeight_mbom 	= (ArrayList<ArrayList<String>>)out[2] ;//[Parent Item, Child Item, Child Item Type]				
			
			//edit expert system data that contains .id
//			for(String key: Constants.expertRecord_keyList){			
//				if (expSystemMap.containsKey(key)){
//					String val = expSystemMap.get(key).toString();
//					
//					if ((key.contains(".id")) || ArrayUtils.contains(Constants.extract_neededString, key)){
//						String[] arrOfStr = val.split("/");
//						val = arrOfStr[0].trim();
//						arrOfStr = val.split("_");
//						val = arrOfStr[0].trim();
//					}
//					
//					//change the data
//					allMap.put(key, val);
//				}																										
//			}		
 		
			//-----------------------------------------------------
			//remove development info from key that contains '.id'
			//-----------------------------------------------------
			for(Object key: expSystemMap.keySet()){
				  String strkey = (String)key;
					String val = expSystemMap.get(key).toString();
					
					if ((strkey.contains(".id")) || ArrayUtils.contains(Constants.extract_neededString, strkey)){
						String[] arrOfStr = val.split("/");
						val = arrOfStr[0].trim();
						arrOfStr = val.split("_");
						val = arrOfStr[0].trim();
					}
					
					//change the data
					allMap.put(strkey, val);				 																										
			}				
			
			//----------------------- INFLATION DIMENSION ----------------------------
			//------------------------------------------------------------------------
			
			int ODLowerLimit = 0, SWLowerLimit = 0, static_load_radius_min = 0;
			int ODUpperLimit = 9999, SWUpperLimit = 9999, static_load_radius_max = 9999;
						
			Set<String> allMap_keys = expSystemMap.keySet();
			for(String k:allMap_keys){
				
				//REQUIREMENT
				if(k.startsWith("Calculate dimension tolerance standard.RegulationStandardToleranceList.RegulationClassification")){
					String requirement_name = expSystemMap.get(k).toString();
					
				  //multiple selection will have index at the string's end
					//no index will give us empty string
					String index = CommonTools.getNumberFromString(k);
					
					if(requirement_name.contains("ETRTO")){
						String new_key = "Calculate dimension tolerance standard.RegulationStandardToleranceList.ODLowerLimit" + index;						
						allMap.put("outerdiameter_etrto_min", expSystemMap.containsKey(new_key)? expSystemMap.get(new_key).toString(): "");
						
						new_key = "Calculate dimension tolerance standard.RegulationStandardToleranceList.ODUpperLimit" + index;							
						allMap.put("outerdiameter_etrto_max", expSystemMap.containsKey(new_key)? expSystemMap.get(new_key).toString(): "");
						
						new_key = "Calculate dimension tolerance standard.RegulationStandardToleranceList.SWLowerLimit" + index;						
						allMap.put("sectionwidth_etrto_min", expSystemMap.containsKey(new_key)? expSystemMap.get(new_key).toString(): "");
						
						new_key = "Calculate dimension tolerance standard.RegulationStandardToleranceList.SWUpperLimit" + index;							
						allMap.put("sectionwidth_etrto_max", expSystemMap.containsKey(new_key)? expSystemMap.get(new_key).toString(): "");						
						
					}else if(requirement_name.contains("TRA")){
						String new_key = "Calculate dimension tolerance standard.RegulationStandardToleranceList.ODLowerLimit" + index;						
						allMap.put("outerdiameter_tra_min", expSystemMap.containsKey(new_key)? expSystemMap.get(new_key).toString(): "");
						
						new_key = "Calculate dimension tolerance standard.RegulationStandardToleranceList.ODUpperLimit" + index;							
						allMap.put("outerdiameter_tra_max", expSystemMap.containsKey(new_key)? expSystemMap.get(new_key).toString(): "");
						
						new_key = "Calculate dimension tolerance standard.RegulationStandardToleranceList.SWLowerLimit" + index;						
						allMap.put("sectionwidth_tra_min", expSystemMap.containsKey(new_key)? expSystemMap.get(new_key).toString(): "");
						
						new_key = "Calculate dimension tolerance standard.RegulationStandardToleranceList.SWUpperLimit" + index;							
						allMap.put("sectionwidth_tra_max", expSystemMap.containsKey(new_key)? expSystemMap.get(new_key).toString(): "");							
						
					}else if(requirement_name.contains("SNI")){
						String new_key = "Calculate dimension tolerance standard.RegulationStandardToleranceList.ODLowerLimit" + index;			
						allMap.put("outerdiameter_sni_min", expSystemMap.containsKey(new_key)? expSystemMap.get(new_key).toString(): "");
						
						new_key = "Calculate dimension tolerance standard.RegulationStandardToleranceList.ODUpperLimit" + index;	
						allMap.put("outerdiameter_sni_max", expSystemMap.containsKey(new_key)? expSystemMap.get(new_key).toString(): "");
						
						new_key = "Calculate dimension tolerance standard.RegulationStandardToleranceList.SWLowerLimit" + index;						
						allMap.put("sectionwidth_sni_min", expSystemMap.containsKey(new_key)? expSystemMap.get(new_key).toString(): "");
						
						new_key = "Calculate dimension tolerance standard.RegulationStandardToleranceList.SWUpperLimit" + index;							
						allMap.put("sectionwidth_sni_max", expSystemMap.containsKey(new_key)? expSystemMap.get(new_key).toString(): "");							
					}					
					
				}
								
				//INFLATION DIMENSION
				if(k.startsWith("Calculate dimension tolerance standard.RegulationStandardToleranceList.ODLowerLimit")){
					String val = expSystemMap.get(k).toString();
					if(CommonTools.isNumeric(val)){
						int _ODLowerLimit = Integer.parseInt(val);						
						ODLowerLimit =  _ODLowerLimit > ODLowerLimit ? _ODLowerLimit: ODLowerLimit;							
					}
				} 
				
			  //INFLATION DIMENSION
				if(k.startsWith("Calculate dimension tolerance standard.RegulationStandardToleranceList.ODUpperLimit")){
					String val = expSystemMap.get(k).toString();
					if(CommonTools.isNumeric(val)){
						int _ODUpperLimit = Integer.parseInt(val);						
						ODUpperLimit =  _ODUpperLimit < ODUpperLimit ? _ODUpperLimit: ODUpperLimit;								
					}
				}		
				
			  //INFLATION DIMENSION
				if(k.startsWith("Calculate dimension tolerance standard.RegulationStandardToleranceList.SWLowerLimit")){
					String val = expSystemMap.get(k).toString();
					if(CommonTools.isNumeric(val)){
						//System.out.println("itemId:"+itemId+",SWLowerLimit key: "+k+", val: "+val);
						int _SWLowerLimit = Integer.parseInt(val);	
						SWLowerLimit = _SWLowerLimit > SWLowerLimit ? _SWLowerLimit : SWLowerLimit;							
					}
				}		
				
			  //INFLATION DIMENSION
				if(k.startsWith("Calculate dimension tolerance standard.RegulationStandardToleranceList.SWUpperLimit")){
					String val = expSystemMap.get(k).toString();
					if(CommonTools.isNumeric(val)){
						int _SWUpperLimit = Integer.parseInt(val);	
						SWUpperLimit = _SWUpperLimit < SWUpperLimit ? _SWUpperLimit : SWUpperLimit;						
					}
				}
				
				if(k.startsWith("Select pressure and load.RegulationAndToleranceList.StaticLoadRadius")){
									
					String val = expSystemMap.get(k).toString();

					if (!CommonTools.isNullorEmpty(val)){
						String[] minMaxVal = Tools.getMinMaxFromString(val);
						
						minMaxVal = Tools.validateStringResult(minMaxVal);
						
						if(!CommonTools.isNullorEmpty(minMaxVal[0]) && !CommonTools.isNullorEmpty(minMaxVal[1])){
							int minVal = Integer.parseInt(minMaxVal[0]);
							int maxVal = Integer.parseInt(minMaxVal[1]);
							
							static_load_radius_min = minVal > static_load_radius_min ?  minVal: static_load_radius_min;
							static_load_radius_max = maxVal < static_load_radius_max ?  maxVal: static_load_radius_max;
							//System.out.println("itemId:"+itemId+", static load radius min: "+static_load_radius_min+" ,max: "+static_load_radius_max);
							
							String index = CommonTools.getNumberFromString(k);
							String new_key = "Calculate dimension tolerance standard.RegulationStandardToleranceList.RegulationClassification" + index;
							String requirement_name = expSystemMap.containsKey(new_key)? expSystemMap.get(new_key).toString() : "";
							
							if(requirement_name.contains("ETRTO")){
								if(!allMap.containsKey("staticloadradius_specification_min"))
									allMap.put("staticloadradius_specification_min", ""+static_load_radius_min);
								if(!allMap.containsKey("staticloadradius_specification_max"))
									allMap.put("staticloadradius_specification_max", ""+static_load_radius_max);
								
								allMap.put("staticloadradius_etrto_min", ""+static_load_radius_min);
								allMap.put("staticloadradius_etrto_max", ""+static_load_radius_max);
								
							}else if(requirement_name.contains("TRA")){
								if(!allMap.containsKey("staticloadradius_specification_min"))
									allMap.put("staticloadradius_specification_min", ""+static_load_radius_min);									
								if(!allMap.containsKey("staticloadradius_specification_max"))
									allMap.put("staticloadradius_specification_max", ""+static_load_radius_max);
													 
								allMap.put("staticloadradius_tra_min", ""+static_load_radius_min);
								allMap.put("staticloadradius_tra_max", ""+static_load_radius_max);								
								
							}else if(requirement_name.contains("SNI")){
								if(!allMap.containsKey("staticloadradius_specification_min"))
									allMap.put("staticloadradius_specification_min", ""+static_load_radius_min);									
								if(!allMap.containsKey("staticloadradius_specification_max"))
									allMap.put("staticloadradius_specification_max", ""+static_load_radius_max);
								
								allMap.put("staticloadradius_sni_min", ""+static_load_radius_min);
								allMap.put("staticloadradius_sni_max", ""+static_load_radius_max);																
							}
							
						}		
						
					}
					//else{
					//	System.out.println("itemId:"+itemId+", StaticLoadRadius IS EMPTY: (key: "+k+", val: "+val+")");
					//}
				}
								
				//if ENDURANCE TEST(S) is/are also selected
				if(k.startsWith("Determine drum test standard.EnduranceTestCriterion.TestStandardNumber")){
					String endurance_test_name = expSystemMap.get(k).toString();
					
					//multiple selection will have index at the string's end
					//no index will give us empty string
					String index = CommonTools.getNumberFromString(k); 
					String new_target_key = "Determine drum test standard.EnduranceTestCriterion.TARGET" + index;
					String new_stand_key = "Determine drum test standard.EnduranceTestCriterion.STAND" + index;
					String new_legal_key = "Determine drum test standard.EnduranceTestCriterion.LEGAL" + index;		
					
					String[] kmH_target = expSystemMap.containsKey(new_target_key) ? Tools.splitBracket(expSystemMap.get(new_target_key).toString()) : null; 
					String[] kmH_standard = expSystemMap.containsKey(new_stand_key) ? Tools.splitBracket(expSystemMap.get(new_stand_key).toString()) : null; 
					String[] kmH_legal = expSystemMap.containsKey(new_legal_key) ? Tools.splitBracket(expSystemMap.get(new_legal_key).toString()) : null;	
					
					kmH_target 		= Tools.validateStringResult(kmH_target);
					kmH_standard 	= Tools.validateStringResult(kmH_standard);
					kmH_legal 		= Tools.validateStringResult(kmH_legal);
					
					String endurance_stand_value = expSystemMap.containsKey(new_stand_key) ? expSystemMap.get(new_stand_key).toString(): null;
					
					if(endurance_test_name.equalsIgnoreCase("CL02")){
						if(endurance_stand_value != null)
							allMap.put("endurance_km_h_CL02", endurance_stand_value);
													
						if(!CommonTools.isNullorEmpty(kmH_target)){
							allMap.put("inf_dim_safety_endurance_CL02_target_km", kmH_target[0]);
							allMap.put("inf_dim_safety_endurance_CL02_target_h", kmH_target[1]);
						}
						if(!CommonTools.isNullorEmpty(kmH_standard)){
							allMap.put("inf_dim_safety_endurance_CL02_standard_km", kmH_standard[0]);
							allMap.put("inf_dim_safety_endurance_CL02_standard_h", kmH_standard[1]);
						}
						if(!CommonTools.isNullorEmpty(kmH_legal)){
							allMap.put("inf_dim_safety_endurance_CL02_legal_km", kmH_legal[0]);
							allMap.put("inf_dim_safety_endurance_CL02_legal_h", kmH_legal[1]);
						}							
													
					}else if(endurance_test_name.equalsIgnoreCase("CL08")){
						if(endurance_stand_value != null)
							allMap.put("endurance_km_h_CL08", endurance_stand_value);	
						
						if(!CommonTools.isNullorEmpty(kmH_target)){
							allMap.put("inf_dim_safety_endurance_CL08_target_km", kmH_target[0]);
							allMap.put("inf_dim_safety_endurance_CL08_target_h", kmH_target[1]);
						}
						if(!CommonTools.isNullorEmpty(kmH_standard)){
							allMap.put("inf_dim_safety_endurance_CL08_standard_km", kmH_standard[0]);
							allMap.put("inf_dim_safety_endurance_CL08_standard_h", kmH_standard[1]);
						}
						if(!CommonTools.isNullorEmpty(kmH_legal)){
							allMap.put("inf_dim_safety_endurance_CL08_legal_km", kmH_legal[0]);
							allMap.put("inf_dim_safety_endurance_CL08_legal_h", kmH_legal[1]);
						}								
													
					}else if(endurance_test_name.equalsIgnoreCase("LL05")){
						if(endurance_stand_value != null)
							allMap.put("endurance_km_h_LL05", endurance_stand_value);
						
						if(!CommonTools.isNullorEmpty(kmH_target)){
							allMap.put("inf_dim_safety_endurance_LL05_target_km", kmH_target[0]);
							allMap.put("inf_dim_safety_endurance_LL05_target_h", kmH_target[1]);
						}
						if(!CommonTools.isNullorEmpty(kmH_standard)){
							allMap.put("inf_dim_safety_endurance_LL05_standard_km", kmH_standard[0]);
							allMap.put("inf_dim_safety_endurance_LL05_standard_h", kmH_standard[1]);
						}
						if(!CommonTools.isNullorEmpty(kmH_legal)){
							allMap.put("inf_dim_safety_endurance_LL05_legal_km", kmH_legal[0]);
							allMap.put("inf_dim_safety_endurance_LL05_legal_h", kmH_legal[1]);
						}							
						
					}else if(endurance_test_name.equalsIgnoreCase("LL09")){
						if(endurance_stand_value != null)
							allMap.put("endurance_km_h_LL09", endurance_stand_value);
						
						if(!CommonTools.isNullorEmpty(kmH_target)){
							allMap.put("inf_dim_safety_endurance_LL09_target_km", kmH_target[0]);
							allMap.put("inf_dim_safety_endurance_LL09_target_h", kmH_target[1]);
						}
						if(!CommonTools.isNullorEmpty(kmH_standard)){
							allMap.put("inf_dim_safety_endurance_LL09_standard_km", kmH_standard[0]);
							allMap.put("inf_dim_safety_endurance_LL09_standard_h", kmH_standard[1]);
						}
						if(!CommonTools.isNullorEmpty(kmH_legal)){
							allMap.put("inf_dim_safety_endurance_LL09_legal_km", kmH_legal[0]);
							allMap.put("inf_dim_safety_endurance_LL09_legal_h", kmH_legal[1]);
						}	
						
					}else if(endurance_test_name.equalsIgnoreCase("PL01")){
						if(endurance_stand_value != null)						
							allMap.put("endurance_km_h_PL01", endurance_stand_value);
						
						if(!CommonTools.isNullorEmpty(kmH_target)){
							allMap.put("inf_dim_safety_endurance_PL01_target_km", kmH_target[0]);
							allMap.put("inf_dim_safety_endurance_PL01_target_h", kmH_target[1]);
						}
						if(!CommonTools.isNullorEmpty(kmH_standard)){
							allMap.put("inf_dim_safety_endurance_PL01_standard_km", kmH_standard[0]);
							allMap.put("inf_dim_safety_endurance_PL01_standard_h", kmH_standard[1]);
						}
						if(!CommonTools.isNullorEmpty(kmH_legal)){
							allMap.put("inf_dim_safety_endurance_PL01_legal_km", kmH_legal[0]);
							allMap.put("inf_dim_safety_endurance_PL01_legal_h", kmH_legal[1]);
						}
						
					}else if(endurance_test_name.equalsIgnoreCase("PL10")){

						if(!CommonTools.isNullorEmpty(kmH_target)){
							allMap.put("inf_dim_safety_endurance_PL10_target_km", kmH_target[0]);
							allMap.put("inf_dim_safety_endurance_PL10_target_h", kmH_target[1]);
						}
						if(!CommonTools.isNullorEmpty(kmH_standard)){
							allMap.put("inf_dim_safety_endurance_PL10_standard_km", kmH_standard[0]);
							allMap.put("inf_dim_safety_endurance_PL10_standard_h", kmH_standard[1]);
						}
						if(!CommonTools.isNullorEmpty(kmH_legal)){
							allMap.put("inf_dim_safety_endurance_PL10_legal_km", kmH_legal[0]);
							allMap.put("inf_dim_safety_endurance_PL10_legal_h", kmH_legal[1]);
						}						
				  }else if(endurance_test_name.equalsIgnoreCase("PL20")){
	
				  	if(!CommonTools.isNullorEmpty(kmH_target)){
							allMap.put("inf_dim_safety_endurance_PL20_target_km", kmH_target[0]);
							allMap.put("inf_dim_safety_endurance_PL20_target_h", kmH_target[1]);
						}
				  	if(!CommonTools.isNullorEmpty(kmH_standard)){
							allMap.put("inf_dim_safety_endurance_PL20_standard_km", kmH_standard[0]);
							allMap.put("inf_dim_safety_endurance_PL20_standard_h", kmH_standard[1]);
						}
				  	if(!CommonTools.isNullorEmpty(kmH_legal)){
							allMap.put("inf_dim_safety_endurance_PL20_legal_km", kmH_legal[0]);
							allMap.put("inf_dim_safety_endurance_PL20_legal_h", kmH_legal[1]);
						}				
						
				  }else if(endurance_test_name.equalsIgnoreCase("PL42")){
				  	if(endurance_stand_value != null)
				  		allMap.put("endurance_km_h_PL42", endurance_stand_value);
						
				  	if(!CommonTools.isNullorEmpty(kmH_target)){
							allMap.put("inf_dim_safety_endurance_PL42_target_km", kmH_target[0]);
							allMap.put("inf_dim_safety_endurance_PL42_target_h", kmH_target[1]);
						}
				  	if(!CommonTools.isNullorEmpty(kmH_standard)){
							allMap.put("inf_dim_safety_endurance_PL42_standard_km", kmH_standard[0]);
							allMap.put("inf_dim_safety_endurance_PL42_standard_h", kmH_standard[1]);
						}
				  	if(!CommonTools.isNullorEmpty(kmH_legal)){
							allMap.put("inf_dim_safety_endurance_PL42_legal_km", kmH_legal[0]);
							allMap.put("inf_dim_safety_endurance_PL42_legal_h", kmH_legal[1]);
						}							
						
					}else if(endurance_test_name.equalsIgnoreCase("PP01")){
						if(endurance_stand_value != null)
							allMap.put("endurance_km_h_PP01", endurance_stand_value);			
						
						if(!CommonTools.isNullorEmpty(kmH_target)){
							allMap.put("inf_dim_safety_endurance_PP01_target_km", kmH_target[0]);
							allMap.put("inf_dim_safety_endurance_PP01_target_h", kmH_target[1]);
						}
						if(!CommonTools.isNullorEmpty(kmH_standard)){
							allMap.put("inf_dim_safety_endurance_PP01_standard_km", kmH_standard[0]);
							allMap.put("inf_dim_safety_endurance_PP01_standard_h", kmH_standard[1]);
						}
						if(!CommonTools.isNullorEmpty(kmH_legal)){
							allMap.put("inf_dim_safety_endurance_PP01_legal_km", kmH_legal[0]);
							allMap.put("inf_dim_safety_endurance_PP01_legal_h", kmH_legal[1]);
						}									
				  }	
					
				}
				
				//if HIGHSPEED TEST(S) is/are also selected
				if(k.startsWith("Determine drum test standard.HighSpeedAndEnduranceTestCriterion.TestStandardNumber")){
					String test_name = expSystemMap.get(k).toString();
					
				  //multiple selection will have index at the string's end
					//no index will give us empty string
					String index = CommonTools.getNumberFromString(k); 
					String new_target_key = "Determine drum test standard.HighSpeedAndEnduranceTestCriterion.TARGET" + index;
					String new_stand_key = "Determine drum test standard.HighSpeedAndEnduranceTestCriterion.STAND" + index;
					String new_legal_key = "Determine drum test standard.HighSpeedAndEnduranceTestCriterion.LEGAL" + index;
					
					String[] kmh_minutes_target = expSystemMap.containsKey(new_target_key) ? Tools.splitBracket(expSystemMap.get(new_target_key).toString()) : null; 
					String[] kmh_minutes_standard = expSystemMap.containsKey(new_stand_key) ? Tools.splitBracket(expSystemMap.get(new_stand_key).toString()) : null; 
					String[] kmh_minutes_legal = expSystemMap.containsKey(new_legal_key) ? Tools.splitBracket(expSystemMap.get(new_legal_key).toString()) : null;		
					
					kmh_minutes_target 		= Tools.validateStringResult(kmh_minutes_target);
					kmh_minutes_standard 	= Tools.validateStringResult(kmh_minutes_standard);
					kmh_minutes_legal 		= Tools.validateStringResult(kmh_minutes_legal);
															
					String val_STAND = expSystemMap.containsKey(new_stand_key) ? expSystemMap.get(new_stand_key).toString(): null;
											
					if(test_name.equalsIgnoreCase("CS01")){
						if(val_STAND != null)	
							allMap.put("highspeed_km_h_min_CS01", val_STAND);
	
						if(!CommonTools.isNullorEmpty(kmh_minutes_target)){
							allMap.put("inf_dim_safety_endurance_CS01_target_kmh", kmh_minutes_target[0]);
							allMap.put("inf_dim_safety_endurance_CS01_target_minutes", kmh_minutes_target[1]);
						}
						if(!CommonTools.isNullorEmpty(kmh_minutes_standard)){
							allMap.put("inf_dim_safety_endurance_CS01_standard_kmh", kmh_minutes_standard[0]);
							allMap.put("inf_dim_safety_endurance_CS01_standard_kmh", kmh_minutes_standard[1]);
						}
						if(!CommonTools.isNullorEmpty(kmh_minutes_legal)){
							allMap.put("inf_dim_safety_endurance_CS01_legal_kmh", kmh_minutes_legal[0]);
							allMap.put("inf_dim_safety_endurance_CS01_legal_kmh", kmh_minutes_legal[1]);
						}							
						
					}else if(test_name.equalsIgnoreCase("LS03")){
						if(val_STAND != null)	
							allMap.put("highspeed_km_h_min_LS03", val_STAND);	
						if(!CommonTools.isNullorEmpty(kmh_minutes_target)){
							allMap.put("inf_dim_safety_endurance_LS03_target_kmh", kmh_minutes_target[0]);
							allMap.put("inf_dim_safety_endurance_LS03_target_minutes", kmh_minutes_target[1]);
						}
						if(!CommonTools.isNullorEmpty(kmh_minutes_standard)){
							allMap.put("inf_dim_safety_endurance_LS03_standard_kmh", kmh_minutes_standard[0]);
							allMap.put("inf_dim_safety_endurance_LS03_standard_kmh", kmh_minutes_standard[1]);
						}
						if(!CommonTools.isNullorEmpty(kmh_minutes_legal)){
							allMap.put("inf_dim_safety_endurance_LS03_legal_kmh", kmh_minutes_legal[0]);
							allMap.put("inf_dim_safety_endurance_LS03_legal_kmh", kmh_minutes_legal[1]);
						}	
						
					}else if(test_name.equalsIgnoreCase("LS09")){
						if(val_STAND != null)	
							allMap.put("highspeed_km_h_min_LS09", val_STAND);
						if(!CommonTools.isNullorEmpty(kmh_minutes_target)){
							allMap.put("inf_dim_safety_endurance_LS09_target_kmh", kmh_minutes_target[0]);
							allMap.put("inf_dim_safety_endurance_LS09_target_minutes", kmh_minutes_target[1]);
						}
						if(!CommonTools.isNullorEmpty(kmh_minutes_standard)){
							allMap.put("inf_dim_safety_endurance_LS09_standard_kmh", kmh_minutes_standard[0]);
							allMap.put("inf_dim_safety_endurance_LS09_standard_kmh", kmh_minutes_standard[1]);
						}
						if(!CommonTools.isNullorEmpty(kmh_minutes_legal)){
							allMap.put("inf_dim_safety_endurance_LS09_legal_kmh", kmh_minutes_legal[0]);
							allMap.put("inf_dim_safety_endurance_LS09_legal_kmh", kmh_minutes_legal[1]);
						}	
						
					}else if(test_name.equalsIgnoreCase("PS01")){
						if(val_STAND != null)	
							allMap.put("highspeed_km_h_min_PS01", val_STAND);
						if(!CommonTools.isNullorEmpty(kmh_minutes_target)){
							allMap.put("inf_dim_safety_endurance_PS01_target_kmh", kmh_minutes_target[0]);
							allMap.put("inf_dim_safety_endurance_PS01_target_minutes", kmh_minutes_target[1]);
						}
						if(!CommonTools.isNullorEmpty(kmh_minutes_standard)){
							allMap.put("inf_dim_safety_endurance_PS01_standard_kmh", kmh_minutes_standard[0]);
							allMap.put("inf_dim_safety_endurance_PS01_standard_kmh", kmh_minutes_standard[1]);
						}
						if(!CommonTools.isNullorEmpty(kmh_minutes_legal)){
							allMap.put("inf_dim_safety_endurance_PS01_legal_kmh", kmh_minutes_legal[0]);
							allMap.put("inf_dim_safety_endurance_PS01_legal_kmh", kmh_minutes_legal[1]);
						}	
						
					}else if(test_name.equalsIgnoreCase("PS09")){
						if(val_STAND != null)	
							allMap.put("highspeed_km_h_min_PS09", val_STAND);
						if(!CommonTools.isNullorEmpty(kmh_minutes_target)){
							allMap.put("inf_dim_safety_endurance_PS09_target_kmh", kmh_minutes_target[0]);
							allMap.put("inf_dim_safety_endurance_PS09_target_minutes", kmh_minutes_target[1]);
						}
						if(!CommonTools.isNullorEmpty(kmh_minutes_standard)){
							allMap.put("inf_dim_safety_endurance_PS09_standard_kmh", kmh_minutes_standard[0]);
							allMap.put("inf_dim_safety_endurance_PS09_standard_kmh", kmh_minutes_standard[1]);
						}
						if(!CommonTools.isNullorEmpty(kmh_minutes_legal)){
							allMap.put("inf_dim_safety_endurance_PS09_legal_kmh", kmh_minutes_legal[0]);
							allMap.put("inf_dim_safety_endurance_PS09_legal_kmh", kmh_minutes_legal[1]);
						}	
						
					}else if(test_name.equalsIgnoreCase("PS10")){

						if(!CommonTools.isNullorEmpty(kmh_minutes_target)){
							allMap.put("inf_dim_safety_endurance_PS10_target_kmh", kmh_minutes_target[0]);
							allMap.put("inf_dim_safety_endurance_PS10_target_minutes", kmh_minutes_target[1]);
						}
						if(!CommonTools.isNullorEmpty(kmh_minutes_standard)){
							allMap.put("inf_dim_safety_endurance_PS10_standard_kmh", kmh_minutes_standard[0]);
							allMap.put("inf_dim_safety_endurance_PS10_standard_kmh", kmh_minutes_standard[1]);
						}
						if(!CommonTools.isNullorEmpty(kmh_minutes_legal)){
							allMap.put("inf_dim_safety_endurance_PS10_legal_kmh", kmh_minutes_legal[0]);
							allMap.put("inf_dim_safety_endurance_PS10_legal_kmh", kmh_minutes_legal[1]);
						}	
						
					}else if(test_name.equalsIgnoreCase("PS11")){
						if(val_STAND != null)	
							allMap.put("highspeed_km_h_min_PS11", val_STAND);		
						if(!CommonTools.isNullorEmpty(kmh_minutes_target)){
							allMap.put("inf_dim_safety_endurance_PS11_target_kmh", kmh_minutes_target[0]);
							allMap.put("inf_dim_safety_endurance_PS11_target_minutes", kmh_minutes_target[1]);
						}
						if(!CommonTools.isNullorEmpty(kmh_minutes_standard)){
							allMap.put("inf_dim_safety_endurance_PS11_standard_kmh", kmh_minutes_standard[0]);
							allMap.put("inf_dim_safety_endurance_PS11_standard_kmh", kmh_minutes_standard[1]);
						}
						if(!CommonTools.isNullorEmpty(kmh_minutes_legal)){
							allMap.put("inf_dim_safety_endurance_PS11_legal_kmh", kmh_minutes_legal[0]);
							allMap.put("inf_dim_safety_endurance_PS11_legal_kmh", kmh_minutes_legal[1]);
						}	
						
				  }else if(test_name.equalsIgnoreCase("PS13")){
						if(val_STAND != null)	
							allMap.put("highspeed_km_h_min_PS13", val_STAND);	
						if(!CommonTools.isNullorEmpty(kmh_minutes_target)){
							allMap.put("inf_dim_safety_endurance_PS13_target_kmh", kmh_minutes_target[0]);
							allMap.put("inf_dim_safety_endurance_PS13_target_minutes", kmh_minutes_target[1]);
						}
						if(!CommonTools.isNullorEmpty(kmh_minutes_standard)){
							allMap.put("inf_dim_safety_endurance_PS13_standard_kmh", kmh_minutes_standard[0]);
							allMap.put("inf_dim_safety_endurance_PS13_standard_kmh", kmh_minutes_standard[1]);
						}
						if(!CommonTools.isNullorEmpty(kmh_minutes_legal)){
							allMap.put("inf_dim_safety_endurance_PS13_legal_kmh", kmh_minutes_legal[0]);
							allMap.put("inf_dim_safety_endurance_PS13_legal_kmh", kmh_minutes_legal[1]);
						}
						
				  }else if(test_name.equalsIgnoreCase("PS14")){
				  	if(val_STAND != null)	
				  		allMap.put("highspeed_km_h_min_PS14", val_STAND);
				  	if(!CommonTools.isNullorEmpty(kmh_minutes_target)){
							allMap.put("inf_dim_safety_endurance_PS14_target_kmh", kmh_minutes_target[0]);
							allMap.put("inf_dim_safety_endurance_PS14_target_minutes", kmh_minutes_target[1]);
						}
				  	if(!CommonTools.isNullorEmpty(kmh_minutes_standard)){
							allMap.put("inf_dim_safety_endurance_PS14_standard_kmh", kmh_minutes_standard[0]);
							allMap.put("inf_dim_safety_endurance_PS14_standard_kmh", kmh_minutes_standard[1]);
						}
				  	if(!CommonTools.isNullorEmpty(kmh_minutes_legal)){
							allMap.put("inf_dim_safety_endurance_PS14_legal_kmh", kmh_minutes_legal[0]);
							allMap.put("inf_dim_safety_endurance_PS14_legal_kmh", kmh_minutes_legal[1]);
						}
						
					}else if(test_name.equalsIgnoreCase("PS20")){
						if(val_STAND != null)	
							allMap.put("highspeed_km_h_min_PS20", val_STAND);	
						if(!CommonTools.isNullorEmpty(kmh_minutes_target)){
							allMap.put("inf_dim_safety_endurance_PS20_target_kmh", kmh_minutes_target[0]);
							allMap.put("inf_dim_safety_endurance_PS20_target_minutes", kmh_minutes_target[1]);
						}
						if(!CommonTools.isNullorEmpty(kmh_minutes_standard)){
							allMap.put("inf_dim_safety_endurance_PS20_standard_kmh", kmh_minutes_standard[0]);
							allMap.put("inf_dim_safety_endurance_PS20_standard_kmh", kmh_minutes_standard[1]);
						}
						if(!CommonTools.isNullorEmpty(kmh_minutes_legal)){
							allMap.put("inf_dim_safety_endurance_PS20_legal_kmh", kmh_minutes_legal[0]);
							allMap.put("inf_dim_safety_endurance_PS20_legal_kmh", kmh_minutes_legal[1]);
						}
						
					}else if(test_name.equalsIgnoreCase("PS30")){
				  	if(val_STAND != null)	
				  		allMap.put("highspeed_km_h_min_PS30", val_STAND);	
				  	if(!CommonTools.isNullorEmpty(kmh_minutes_target)){
							allMap.put("inf_dim_safety_endurance_PS30_target_kmh", kmh_minutes_target[0]);
							allMap.put("inf_dim_safety_endurance_PS30_target_minutes", kmh_minutes_target[1]);
						}
				  	if(!CommonTools.isNullorEmpty(kmh_minutes_standard)){
							allMap.put("inf_dim_safety_endurance_PS30_standard_kmh", kmh_minutes_standard[0]);
							allMap.put("inf_dim_safety_endurance_PS30_standard_kmh", kmh_minutes_standard[1]);
						}
				  	if(!CommonTools.isNullorEmpty(kmh_minutes_legal)){
							allMap.put("inf_dim_safety_endurance_PS30_legal_kmh", kmh_minutes_legal[0]);
							allMap.put("inf_dim_safety_endurance_PS30_legal_kmh", kmh_minutes_legal[1]);
						}
						
				  }else if(test_name.equalsIgnoreCase("PS51")){
						if(val_STAND != null)	
							allMap.put("highspeed_km_h_min_PS51", val_STAND);
						if(!CommonTools.isNullorEmpty(kmh_minutes_target)){
							allMap.put("inf_dim_safety_endurance_PS51_target_kmh", kmh_minutes_target[0]);
							allMap.put("inf_dim_safety_endurance_PS51_target_minutes", kmh_minutes_target[1]);
						}
						if(!CommonTools.isNullorEmpty(kmh_minutes_standard)){
							allMap.put("inf_dim_safety_endurance_PS51_standard_kmh", kmh_minutes_standard[0]);
							allMap.put("inf_dim_safety_endurance_PS51_standard_kmh", kmh_minutes_standard[1]);
						}
						if(!CommonTools.isNullorEmpty(kmh_minutes_legal)){
							allMap.put("inf_dim_safety_endurance_PS51_legal_kmh", kmh_minutes_legal[0]);
							allMap.put("inf_dim_safety_endurance_PS51_legal_kmh", kmh_minutes_legal[1]);
						}						
					}			
				 
				}				
				
			}
			
			if(ODLowerLimit != 0)
				allMap.put("outerdiameter_min", ""+ODLowerLimit);
			
			if(ODUpperLimit != 9999)
				allMap.put("outerdiameter_max", ""+ODUpperLimit);			
			
			if(SWLowerLimit != 0)
				allMap.put("sectionwidth_min", ""+SWLowerLimit);
			
			if(SWUpperLimit != 9999)
				allMap.put("sectionwidth_max", ""+SWUpperLimit);
			
			if(static_load_radius_min != 0)
					allMap.put("static_load_radius_min",""+static_load_radius_min);
			
			if(static_load_radius_max != 9999)
				allMap.put("static_load_radius_max",""+static_load_radius_max);			
						
			//TEST CONDITION
			String key_to_inspect = "Determine plunger standard.RegulationPlungerStandard.TestCondition";
			if(expSystemMap.containsKey(key_to_inspect)){				
				allMap.put("breakingenergy_test_method", expSystemMap.get(key_to_inspect).toString());
			}				

			key_to_inspect = "Determine bead unseating standard.RegulationBeadUnseatingStandard.TestCondition";
			if(expSystemMap.containsKey(key_to_inspect)){				
				allMap.put("bead_unseting_test_method", expSystemMap.get(key_to_inspect).toString());
			}					
			
			//BREAKING ENERGY
			 key_to_inspect = "Determine plunger standard.RegulationPlungerStandard.STD";
			if(expSystemMap.containsKey(key_to_inspect)){				
				allMap.put("breakingenergy_specification_min", expSystemMap.get(key_to_inspect).toString());
			}
			
			key_to_inspect = "Determine plunger standard.RegulationPlungerStandard.TARGET";
			if(expSystemMap.containsKey(key_to_inspect)){				
				allMap.put("breakingenergy_target_min", expSystemMap.get(key_to_inspect).toString());
			}
			
			//BEAD UNSETING
			key_to_inspect = "Determine bead unseating standard.RegulationBeadUnseatingStandard.TARGET";
			if(expSystemMap.containsKey(key_to_inspect)){				
				allMap.put("bead_unseting_target_min", expSystemMap.get(key_to_inspect).toString());
			}	
			
			key_to_inspect = "Determine bead unseating standard.RegulationBeadUnseatingStandard.STD";
			if(expSystemMap.containsKey(key_to_inspect)){				
				allMap.put("bead_unseting_specification_min", expSystemMap.get(key_to_inspect).toString());
			}			
			
			//BEAD FIT		
			key_to_inspect = "Determine rim fit.RegulationFitRim.MinimumMountingPressure";
			if(expSystemMap.containsKey(key_to_inspect)){				
				allMap.put("bead_fit_press_specification_min", expSystemMap.get(key_to_inspect).toString());
			}			
			
			key_to_inspect = "Determine rim fit.RegulationFitRim.MaximumMountingPressure";
			if(expSystemMap.containsKey(key_to_inspect)){				
				allMap.put("bead_fit_press_specification_max", expSystemMap.get(key_to_inspect).toString());
			}			
			
			//--------------------------------------------------- ENDURANCE --------------------------------------------------
			//in case NO Determine drum test standard.EnduranceTestCriterion.TestStandardNumber
			//-----------------------------------------------------------------------------------------------------------------
			
			//NO SELECTED data
			if(!expSystemMap.containsKey("Determine drum test standard.EnduranceTestCriterion.TestStandardNumber")){
				if(expSystemMap.containsKey("Determine drum test standard.EnduranceTestCriterion")){
					String testData = expSystemMap.get("Determine drum test standard.EnduranceTestCriterion").toString();	
					
					if(testData.startsWith("[")){
						JSONArray jsonArray = JSONArray.fromObject(testData);			
						//System.out.println("input: "+jsonArray);
						
						for(int i=0;i<jsonArray.size();i++){
							String endurance_test_name = "", endurance_stand_value = "" ;
							String[] kmH_target = null, kmH_standard = null, kmH_legal = null;
							
							JSONObject content = jsonArray.getJSONObject(i);
							//System.out.println("content: "+content);
							
							if(content.has("TestStandardNumber"))
								endurance_test_name = content.getString("TestStandardNumber");
								
							if(content.has("STAND")){
								endurance_stand_value = content.getString("STAND");
								kmH_standard = Tools.validateStringResult(Tools.splitBracket(endurance_stand_value));								
							}
															
							if(content.has("TARGET")){
								kmH_target = Tools.validateStringResult(Tools.splitBracket(content.getString("TARGET")));
							}
							
							if(content.has("LEGAL")){
								//System.out.println("["+endurance_test_name+"]content LEGAL: "+content.getString("LEGAL"));
								kmH_legal = Tools.validateStringResult(Tools.splitBracket(content.getString("LEGAL")));													 
							}
														
							//System.out.println("itemId:"+itemId+", endurance_test_name: "+endurance_test_name+", val: "+ endurance_value);
							
							if(endurance_test_name.equalsIgnoreCase("CL02")){
								if(endurance_stand_value != null)
									allMap.put("endurance_km_h_CL02", endurance_stand_value);
															
								if(!CommonTools.isNullorEmpty(kmH_target)){
									allMap.put("inf_dim_safety_endurance_CL02_target_km", kmH_target[0]);
									allMap.put("inf_dim_safety_endurance_CL02_target_h", kmH_target[1]);
								}
								if(!CommonTools.isNullorEmpty(kmH_standard)){
									allMap.put("inf_dim_safety_endurance_CL02_standard_km", kmH_standard[0]);
									allMap.put("inf_dim_safety_endurance_CL02_standard_h", kmH_standard[1]);
								}
								if(!CommonTools.isNullorEmpty(kmH_legal)){
									allMap.put("inf_dim_safety_endurance_CL02_legal_km", kmH_legal[0]);
									allMap.put("inf_dim_safety_endurance_CL02_legal_h", kmH_legal[1]);
								}							
															
							}else if(endurance_test_name.equalsIgnoreCase("CL08")){
								if(endurance_stand_value != null)
									allMap.put("endurance_km_h_CL08", endurance_stand_value);	
								
								if(!CommonTools.isNullorEmpty(kmH_target)){
									allMap.put("inf_dim_safety_endurance_CL08_target_km", kmH_target[0]);
									allMap.put("inf_dim_safety_endurance_CL08_target_h", kmH_target[1]);
								}
								if(!CommonTools.isNullorEmpty(kmH_standard)){
									allMap.put("inf_dim_safety_endurance_CL08_standard_km", kmH_standard[0]);
									allMap.put("inf_dim_safety_endurance_CL08_standard_h", kmH_standard[1]);
								}
								if(!CommonTools.isNullorEmpty(kmH_legal)){
									allMap.put("inf_dim_safety_endurance_CL08_legal_km", kmH_legal[0]);
									allMap.put("inf_dim_safety_endurance_CL08_legal_h", kmH_legal[1]);
								}								
															
							}else if(endurance_test_name.equalsIgnoreCase("LL05")){
								if(endurance_stand_value != null)
									allMap.put("endurance_km_h_LL05", endurance_stand_value);
								
								if(!CommonTools.isNullorEmpty(kmH_target)){
									allMap.put("inf_dim_safety_endurance_LL05_target_km", kmH_target[0]);
									allMap.put("inf_dim_safety_endurance_LL05_target_h", kmH_target[1]);
								}
								if(!CommonTools.isNullorEmpty(kmH_standard)){
									allMap.put("inf_dim_safety_endurance_LL05_standard_km", kmH_standard[0]);
									allMap.put("inf_dim_safety_endurance_LL05_standard_h", kmH_standard[1]);
								}
								if(!CommonTools.isNullorEmpty(kmH_legal)){
									allMap.put("inf_dim_safety_endurance_LL05_legal_km", kmH_legal[0]);
									allMap.put("inf_dim_safety_endurance_LL05_legal_h", kmH_legal[1]);
								}							
								
							}else if(endurance_test_name.equalsIgnoreCase("LL09")){
								if(endurance_stand_value != null)
									allMap.put("endurance_km_h_LL09", endurance_stand_value);
								
								if(!CommonTools.isNullorEmpty(kmH_target)){
									allMap.put("inf_dim_safety_endurance_LL09_target_km", kmH_target[0]);
									allMap.put("inf_dim_safety_endurance_LL09_target_h", kmH_target[1]);
								}
								if(!CommonTools.isNullorEmpty(kmH_standard)){
									allMap.put("inf_dim_safety_endurance_LL09_standard_km", kmH_standard[0]);
									allMap.put("inf_dim_safety_endurance_LL09_standard_h", kmH_standard[1]);
								}
								if(!CommonTools.isNullorEmpty(kmH_legal)){
									allMap.put("inf_dim_safety_endurance_LL09_legal_km", kmH_legal[0]);
									allMap.put("inf_dim_safety_endurance_LL09_legal_h", kmH_legal[1]);
								}	
								
							}else if(endurance_test_name.equalsIgnoreCase("PL01")){
								if(endurance_stand_value != null)						
									allMap.put("endurance_km_h_PL01", endurance_stand_value);
								
								if(!CommonTools.isNullorEmpty(kmH_target)){
									allMap.put("inf_dim_safety_endurance_PL01_target_km", kmH_target[0]);
									allMap.put("inf_dim_safety_endurance_PL01_target_h", kmH_target[1]);
								}
								if(!CommonTools.isNullorEmpty(kmH_standard)){
									allMap.put("inf_dim_safety_endurance_PL01_standard_km", kmH_standard[0]);
									allMap.put("inf_dim_safety_endurance_PL01_standard_h", kmH_standard[1]);
								}
								if(!CommonTools.isNullorEmpty(kmH_legal)){
									allMap.put("inf_dim_safety_endurance_PL01_legal_km", kmH_legal[0]);
									allMap.put("inf_dim_safety_endurance_PL01_legal_h", kmH_legal[1]);
								}
								
							}else if(endurance_test_name.equalsIgnoreCase("PL10")){

								if(!CommonTools.isNullorEmpty(kmH_target)){
									allMap.put("inf_dim_safety_endurance_PL10_target_km", kmH_target[0]);
									allMap.put("inf_dim_safety_endurance_PL10_target_h", kmH_target[1]);
								}
								if(!CommonTools.isNullorEmpty(kmH_standard)){
									allMap.put("inf_dim_safety_endurance_PL10_standard_km", kmH_standard[0]);
									allMap.put("inf_dim_safety_endurance_PL10_standard_h", kmH_standard[1]);
								}
								if(!CommonTools.isNullorEmpty(kmH_legal)){
									allMap.put("inf_dim_safety_endurance_PL10_legal_km", kmH_legal[0]);
									allMap.put("inf_dim_safety_endurance_PL10_legal_h", kmH_legal[1]);
								}						
						  }else if(endurance_test_name.equalsIgnoreCase("PL20")){
			
						  	if(!CommonTools.isNullorEmpty(kmH_target)){
									allMap.put("inf_dim_safety_endurance_PL20_target_km", kmH_target[0]);
									allMap.put("inf_dim_safety_endurance_PL20_target_h", kmH_target[1]);
								}
						  	if(!CommonTools.isNullorEmpty(kmH_standard)){
									allMap.put("inf_dim_safety_endurance_PL20_standard_km", kmH_standard[0]);
									allMap.put("inf_dim_safety_endurance_PL20_standard_h", kmH_standard[1]);
								}
						  	if(!CommonTools.isNullorEmpty(kmH_legal)){
									allMap.put("inf_dim_safety_endurance_PL20_legal_km", kmH_legal[0]);
									allMap.put("inf_dim_safety_endurance_PL20_legal_h", kmH_legal[1]);
								}				
								
						  }else if(endurance_test_name.equalsIgnoreCase("PL42")){
						  	if(endurance_stand_value != null)
						  		allMap.put("endurance_km_h_PL42", endurance_stand_value);
								
						  	if(!CommonTools.isNullorEmpty(kmH_target)){
									allMap.put("inf_dim_safety_endurance_PL42_target_km", kmH_target[0]);
									allMap.put("inf_dim_safety_endurance_PL42_target_h", kmH_target[1]);
								}
						  	if(!CommonTools.isNullorEmpty(kmH_standard)){
									allMap.put("inf_dim_safety_endurance_PL42_standard_km", kmH_standard[0]);
									allMap.put("inf_dim_safety_endurance_PL42_standard_h", kmH_standard[1]);
								}
						  	if(!CommonTools.isNullorEmpty(kmH_legal)){
									allMap.put("inf_dim_safety_endurance_PL42_legal_km", kmH_legal[0]);
									allMap.put("inf_dim_safety_endurance_PL42_legal_h", kmH_legal[1]);
								}							
								
							}else if(endurance_test_name.equalsIgnoreCase("PP01")){
								if(endurance_stand_value != null)
									allMap.put("endurance_km_h_PP01", endurance_stand_value);			
								
								if(!CommonTools.isNullorEmpty(kmH_target)){
									allMap.put("inf_dim_safety_endurance_PP01_target_km", kmH_target[0]);
									allMap.put("inf_dim_safety_endurance_PP01_target_h", kmH_target[1]);
								}
								if(!CommonTools.isNullorEmpty(kmH_standard)){
									allMap.put("inf_dim_safety_endurance_PP01_standard_km", kmH_standard[0]);
									allMap.put("inf_dim_safety_endurance_PP01_standard_h", kmH_standard[1]);
								}
								if(!CommonTools.isNullorEmpty(kmH_legal)){
									//System.out.println("kmH_legal: "+ArrayUtils.toString(kmH_legal));
									allMap.put("inf_dim_safety_endurance_PP01_legal_km", kmH_legal[0]);
									allMap.put("inf_dim_safety_endurance_PP01_legal_h", kmH_legal[1]);
								}									
						  }							
							
						}						
					}
					
				}					
			}			
			
			 
			//---------------------------------------------------------------------------------------------------------------
			//--------------------------------------------------- HIGHSPEED --------------------------------------------------
			//in case NO Determine drum test standard.HighSpeedAndEnduranceTestCriterion.TestStandardNumber
			//-----------------------------------------------------------------------------------------------------------------
			
			//NO SELECTED data
			if(!expSystemMap.containsKey("Determine drum test standard.HighSpeedAndEnduranceTestCriterion.TestStandardNumber")){
				if(expSystemMap.containsKey("Determine drum test standard.HighSpeedAndEnduranceTestCriterion")){
					String testData = expSystemMap.get("Determine drum test standard.HighSpeedAndEnduranceTestCriterion").toString();
					
					if(testData.startsWith("[")){
						JSONArray jsonArray = JSONArray.fromObject(testData);			
						//System.out.println("jsonArray: "+jsonArray);
						
						for(int i=0;i<jsonArray.size();i++){
							String highspeed_test_name = "", highspeed_value = "" ;
							String[] kmh_minutes_target = null, kmh_minutes_standard = null, kmh_minutes_legal = null;
							
							JSONObject content = jsonArray.getJSONObject(i);
							//System.out.println("JSONObject: "+content);
							if(content.has("TestStandardNumber"))
								highspeed_test_name = content.getString("TestStandardNumber");
								
							if(content.has("STAND")){
								highspeed_value = content.getString("STAND");
								kmh_minutes_standard = Tools.validateStringResult(Tools.splitBracket(highspeed_value));
							}
							
							if(content.has("TARGET")){
								kmh_minutes_target = Tools.validateStringResult(Tools.splitBracket(content.getString("TARGET")));
							}
							
							if(content.has("LEGAL")){
								kmh_minutes_legal = Tools.validateStringResult(Tools.splitBracket(content.getString("LEGAL")));
							}								
															
							//System.out.println("itemId:"+itemId+", highspeed_test_name: "+highspeed_test_name+", val: "+highspeed_value);
							
							if(highspeed_test_name.equalsIgnoreCase("CS01")){
								if(highspeed_value != null)	
									allMap.put("highspeed_km_h_min_CS01", highspeed_value);
			
								if(!CommonTools.isNullorEmpty(kmh_minutes_target)){
									allMap.put("inf_dim_safety_endurance_CS01_target_kmh", kmh_minutes_target[0]);
									allMap.put("inf_dim_safety_endurance_CS01_target_minutes", kmh_minutes_target[1]);
								}
								if(!CommonTools.isNullorEmpty(kmh_minutes_standard)){
									allMap.put("inf_dim_safety_endurance_CS01_standard_kmh", kmh_minutes_standard[0]);
									allMap.put("inf_dim_safety_endurance_CS01_standard_kmh", kmh_minutes_standard[1]);
								}
								if(!CommonTools.isNullorEmpty(kmh_minutes_legal)){
									allMap.put("inf_dim_safety_endurance_CS01_legal_kmh", kmh_minutes_legal[0]);
									allMap.put("inf_dim_safety_endurance_CS01_legal_kmh", kmh_minutes_legal[1]);
								}							
								
							}else if(highspeed_test_name.equalsIgnoreCase("LS03")){
								if(highspeed_value != null)	
									allMap.put("highspeed_km_h_min_LS03", highspeed_value);	
								
								if(!CommonTools.isNullorEmpty(kmh_minutes_target)){
									allMap.put("inf_dim_safety_endurance_LS03_target_kmh", kmh_minutes_target[0]);
									allMap.put("inf_dim_safety_endurance_LS03_target_minutes", kmh_minutes_target[1]);
								}
								if(!CommonTools.isNullorEmpty(kmh_minutes_standard)){
									allMap.put("inf_dim_safety_endurance_LS03_standard_kmh", kmh_minutes_standard[0]);
									allMap.put("inf_dim_safety_endurance_LS03_standard_kmh", kmh_minutes_standard[1]);
								}
								if(!CommonTools.isNullorEmpty(kmh_minutes_legal)){
									allMap.put("inf_dim_safety_endurance_LS03_legal_kmh", kmh_minutes_legal[0]);
									allMap.put("inf_dim_safety_endurance_LS03_legal_kmh", kmh_minutes_legal[1]);
								}	
								
							}else if(highspeed_test_name.equalsIgnoreCase("LS09")){
								if(highspeed_value != null)	
									allMap.put("highspeed_km_h_min_LS09", highspeed_value);
								
								if(!CommonTools.isNullorEmpty(kmh_minutes_target)){
									allMap.put("inf_dim_safety_endurance_LS09_target_kmh", kmh_minutes_target[0]);
									allMap.put("inf_dim_safety_endurance_LS09_target_minutes", kmh_minutes_target[1]);
								}
								if(!CommonTools.isNullorEmpty(kmh_minutes_standard)){
									allMap.put("inf_dim_safety_endurance_LS09_standard_kmh", kmh_minutes_standard[0]);
									allMap.put("inf_dim_safety_endurance_LS09_standard_kmh", kmh_minutes_standard[1]);
								}
								if(!CommonTools.isNullorEmpty(kmh_minutes_legal)){
									allMap.put("inf_dim_safety_endurance_LS09_legal_kmh", kmh_minutes_legal[0]);
									allMap.put("inf_dim_safety_endurance_LS09_legal_kmh", kmh_minutes_legal[1]);
								}	
								
							}else if(highspeed_test_name.equalsIgnoreCase("PS01")){
								if(highspeed_value != null)	
									allMap.put("highspeed_km_h_min_PS01", highspeed_value);
								
								if(!CommonTools.isNullorEmpty(kmh_minutes_target)){
									allMap.put("inf_dim_safety_endurance_PS01_target_kmh", kmh_minutes_target[0]);
									allMap.put("inf_dim_safety_endurance_PS01_target_minutes", kmh_minutes_target[1]);
								}
								if(!CommonTools.isNullorEmpty(kmh_minutes_standard)){
									allMap.put("inf_dim_safety_endurance_PS01_standard_kmh", kmh_minutes_standard[0]);
									allMap.put("inf_dim_safety_endurance_PS01_standard_kmh", kmh_minutes_standard[1]);
								}
								if(!CommonTools.isNullorEmpty(kmh_minutes_legal)){
									allMap.put("inf_dim_safety_endurance_PS01_legal_kmh", kmh_minutes_legal[0]);
									allMap.put("inf_dim_safety_endurance_PS01_legal_kmh", kmh_minutes_legal[1]);
								}	
								
							}else if(highspeed_test_name.equalsIgnoreCase("PS09")){
								if(highspeed_value != null)	
									allMap.put("highspeed_km_h_min_PS09", highspeed_value);
								
								if(!CommonTools.isNullorEmpty(kmh_minutes_target)){
									allMap.put("inf_dim_safety_endurance_PS09_target_kmh", kmh_minutes_target[0]);
									allMap.put("inf_dim_safety_endurance_PS09_target_minutes", kmh_minutes_target[1]);
								}
								if(!CommonTools.isNullorEmpty(kmh_minutes_standard)){
									allMap.put("inf_dim_safety_endurance_PS09_standard_kmh", kmh_minutes_standard[0]);
									allMap.put("inf_dim_safety_endurance_PS09_standard_kmh", kmh_minutes_standard[1]);
								}
								if(!CommonTools.isNullorEmpty(kmh_minutes_legal)){
									allMap.put("inf_dim_safety_endurance_PS09_legal_kmh", kmh_minutes_legal[0]);
									allMap.put("inf_dim_safety_endurance_PS09_legal_kmh", kmh_minutes_legal[1]);
								}	
								
							}else if(highspeed_test_name.equalsIgnoreCase("PS10")){
								
								if(!CommonTools.isNullorEmpty(kmh_minutes_target)){
									allMap.put("inf_dim_safety_endurance_PS10_target_kmh", kmh_minutes_target[0]);
									allMap.put("inf_dim_safety_endurance_PS10_target_minutes", kmh_minutes_target[1]);
								}
								if(!CommonTools.isNullorEmpty(kmh_minutes_standard)){
									allMap.put("inf_dim_safety_endurance_PS10_standard_kmh", kmh_minutes_standard[0]);
									allMap.put("inf_dim_safety_endurance_PS10_standard_kmh", kmh_minutes_standard[1]);
								}
								if(!CommonTools.isNullorEmpty(kmh_minutes_legal)){
									allMap.put("inf_dim_safety_endurance_PS10_legal_kmh", kmh_minutes_legal[0]);
									allMap.put("inf_dim_safety_endurance_PS10_legal_kmh", kmh_minutes_legal[1]);
								}	
								
							}else if(highspeed_test_name.equalsIgnoreCase("PS11")){
								if(highspeed_value != null)	
									allMap.put("highspeed_km_h_min_PS11", highspeed_value);		
								
								if(!CommonTools.isNullorEmpty(kmh_minutes_target)){
									allMap.put("inf_dim_safety_endurance_PS11_target_kmh", kmh_minutes_target[0]);
									allMap.put("inf_dim_safety_endurance_PS11_target_minutes", kmh_minutes_target[1]);
								}
								if(!CommonTools.isNullorEmpty(kmh_minutes_standard)){
									allMap.put("inf_dim_safety_endurance_PS11_standard_kmh", kmh_minutes_standard[0]);
									allMap.put("inf_dim_safety_endurance_PS11_standard_kmh", kmh_minutes_standard[1]);
								}
								if(!CommonTools.isNullorEmpty(kmh_minutes_legal)){
									allMap.put("inf_dim_safety_endurance_PS11_legal_kmh", kmh_minutes_legal[0]);
									allMap.put("inf_dim_safety_endurance_PS11_legal_kmh", kmh_minutes_legal[1]);
								}	
								
						  }else if(highspeed_test_name.equalsIgnoreCase("PS13")){
								if(highspeed_value != null)	
									allMap.put("highspeed_km_h_min_PS13", highspeed_value);	
								
								if(!CommonTools.isNullorEmpty(kmh_minutes_target)){
									allMap.put("inf_dim_safety_endurance_PS13_target_kmh", kmh_minutes_target[0]);
									allMap.put("inf_dim_safety_endurance_PS13_target_minutes", kmh_minutes_target[1]);
								}
								if(!CommonTools.isNullorEmpty(kmh_minutes_standard)){
									allMap.put("inf_dim_safety_endurance_PS13_standard_kmh", kmh_minutes_standard[0]);
									allMap.put("inf_dim_safety_endurance_PS13_standard_kmh", kmh_minutes_standard[1]);
								}
								if(!CommonTools.isNullorEmpty(kmh_minutes_legal)){
									allMap.put("inf_dim_safety_endurance_PS13_legal_kmh", kmh_minutes_legal[0]);
									allMap.put("inf_dim_safety_endurance_PS13_legal_kmh", kmh_minutes_legal[1]);
								}
								
						  }else if(highspeed_test_name.equalsIgnoreCase("PS14")){
						  	if(highspeed_value != null)	
						  		allMap.put("highspeed_km_h_min_PS14", highspeed_value);
								
								if(!CommonTools.isNullorEmpty(kmh_minutes_target)){
									allMap.put("inf_dim_safety_endurance_PS14_target_kmh", kmh_minutes_target[0]);
									allMap.put("inf_dim_safety_endurance_PS14_target_minutes", kmh_minutes_target[1]);
								}
								if(!CommonTools.isNullorEmpty(kmh_minutes_standard)){
									allMap.put("inf_dim_safety_endurance_PS14_standard_kmh", kmh_minutes_standard[0]);
									allMap.put("inf_dim_safety_endurance_PS14_standard_kmh", kmh_minutes_standard[1]);
								}
								if(!CommonTools.isNullorEmpty(kmh_minutes_legal)){
									allMap.put("inf_dim_safety_endurance_PS14_legal_kmh", kmh_minutes_legal[0]);
									allMap.put("inf_dim_safety_endurance_PS14_legal_kmh", kmh_minutes_legal[1]);
								}
								
							}else if(highspeed_test_name.equalsIgnoreCase("PS20")){
								if(highspeed_value != null)	
									allMap.put("highspeed_km_h_min_PS20", highspeed_value);	
								
								if(!CommonTools.isNullorEmpty(kmh_minutes_target)){
									allMap.put("inf_dim_safety_endurance_PS20_target_kmh", kmh_minutes_target[0]);
									allMap.put("inf_dim_safety_endurance_PS20_target_minutes", kmh_minutes_target[1]);
								}
								if(!CommonTools.isNullorEmpty(kmh_minutes_standard)){
									allMap.put("inf_dim_safety_endurance_PS20_standard_kmh", kmh_minutes_standard[0]);
									allMap.put("inf_dim_safety_endurance_PS20_standard_kmh", kmh_minutes_standard[1]);
								}
								if(!CommonTools.isNullorEmpty(kmh_minutes_legal)){
									allMap.put("inf_dim_safety_endurance_PS20_legal_kmh", kmh_minutes_legal[0]);
									allMap.put("inf_dim_safety_endurance_PS20_legal_kmh", kmh_minutes_legal[1]);
								}
								
							}else if(highspeed_test_name.equalsIgnoreCase("PS30")){
						  	if(highspeed_value != null)	
						  		allMap.put("highspeed_km_h_min_PS30", highspeed_value);	
								
								if(!CommonTools.isNullorEmpty(kmh_minutes_target)){
									allMap.put("inf_dim_safety_endurance_PS30_target_kmh", kmh_minutes_target[0]);
									allMap.put("inf_dim_safety_endurance_PS30_target_minutes", kmh_minutes_target[1]);
								}
								if(!CommonTools.isNullorEmpty(kmh_minutes_standard)){
									allMap.put("inf_dim_safety_endurance_PS30_standard_kmh", kmh_minutes_standard[0]);
									allMap.put("inf_dim_safety_endurance_PS30_standard_kmh", kmh_minutes_standard[1]);
								}
								if(!CommonTools.isNullorEmpty(kmh_minutes_legal)){
									allMap.put("inf_dim_safety_endurance_PS30_legal_kmh", kmh_minutes_legal[0]);
									allMap.put("inf_dim_safety_endurance_PS30_legal_kmh", kmh_minutes_legal[1]);
								}
								
						  }else if(highspeed_test_name.equalsIgnoreCase("PS51")){
								if(highspeed_value != null)	
									allMap.put("highspeed_km_h_min_PS51", highspeed_value);
								
								if(!CommonTools.isNullorEmpty(kmh_minutes_target)){
									allMap.put("inf_dim_safety_endurance_PS51_target_kmh", kmh_minutes_target[0]);
									allMap.put("inf_dim_safety_endurance_PS51_target_minutes", kmh_minutes_target[1]);
								}
								if(!CommonTools.isNullorEmpty(kmh_minutes_standard)){
									allMap.put("inf_dim_safety_endurance_PS51_standard_kmh", kmh_minutes_standard[0]);
									allMap.put("inf_dim_safety_endurance_PS51_standard_kmh", kmh_minutes_standard[1]);
								}
								if(!CommonTools.isNullorEmpty(kmh_minutes_legal)){
									allMap.put("inf_dim_safety_endurance_PS51_legal_kmh", kmh_minutes_legal[0]);
									allMap.put("inf_dim_safety_endurance_PS51_legal_kmh", kmh_minutes_legal[1]);
								}						
							}						
							
						}						
					}
					
				}					
			}			
			
		  //--------------------------------------------------------------------
			//-------------------- ECE Registration Number -----------------------
		  //--------------------------------------------------------------------
			
			String ece_registration_number = "";
			if(allMap.containsKey("ECER30 Certification")){
				if(!allMap.get("ECER30 Certification").equalsIgnoreCase("NA"))
					ece_registration_number += allMap.get("ECER30 Certification");
			}
			if(allMap.containsKey("ECER54 Certification")){
				if(!allMap.get("ECER54 Certification").equalsIgnoreCase("NA")){
					if(ece_registration_number.length() == 0) ece_registration_number = allMap.get("ECER54 Certification");
					else ece_registration_number += "/"+allMap.get("ECER54 Certification");
				}
			}
			if(allMap.containsKey("ECER117 Certification")){
				if(!allMap.get("ECER117 Certification").equalsIgnoreCase("NA")){
					if(ece_registration_number.length() == 0) ece_registration_number = allMap.get("ECER117 Certification");
					else ece_registration_number += "/"+allMap.get("ECER117 Certification");					
				}
			}			

			if(ece_registration_number.length() != 0)
				allMap.put("ece_registration_number",ece_registration_number);
	
			//------------------------------------------------------------------------
			//-------------------- INFLATION DIMENSION & SAFETY ----------------------
			//------------------------------------------------------------------------
			
			key_to_inspect = "Select pressure and load.GTODStandar";
			if(expSystemMap.containsKey(key_to_inspect)){
				String val = expSystemMap.get(key_to_inspect).toString();
				if(CommonTools.isNumeric(val)){
					int _val = Integer.parseInt(val);	
					allMap.put("outerdiameter_target_min", ""+(_val-2));
					allMap.put("outerdiameter_target_max", ""+(_val+2));
				}
			}
			
			key_to_inspect = "Select pressure and load.GTSWStandar";
			if(expSystemMap.containsKey(key_to_inspect)){
				String val = expSystemMap.get(key_to_inspect).toString();
				if(CommonTools.isNumeric(val)){
					int _val = Integer.parseInt(val);	
					allMap.put("sectionwidth_target_min", ""+(_val-2));
					allMap.put("sectionwidth_target_max", ""+(_val+2));
				}
			}			
			
					
			String transfer_from = allMap.get("Transfer From");
			String gt_standard_source = "";
			key_to_inspect = "Calculate dimension tolerance standard.GTStandardSource";
			if(expSystemMap.containsKey(key_to_inspect)){
				gt_standard_source = expSystemMap.get(key_to_inspect).toString();
			}		
			
			if(transfer_from.equalsIgnoreCase("giti")){
				if(gt_standard_source.equals("车厂标准")){
					key_to_inspect = "Calculate dimension tolerance standard.ODLowerLimit";
					allMap.put("outerdiameter_specification_min", expSystemMap.containsKey(key_to_inspect)? expSystemMap.get(key_to_inspect).toString(): "");
					
					key_to_inspect = "Calculate dimension tolerance standard.ODUpperLimit";
					allMap.put("outerdiameter_specification_max", expSystemMap.containsKey(key_to_inspect)? expSystemMap.get(key_to_inspect).toString(): "");
					
					key_to_inspect = "Calculate dimension tolerance standard.SWLowerLimit";
					allMap.put("sectionwidth_specification_min", expSystemMap.containsKey(key_to_inspect)? expSystemMap.get(key_to_inspect).toString(): "");
					
					key_to_inspect = "Calculate dimension tolerance standard.SWUpperLimit";
					allMap.put("sectionwidth_specification_max", expSystemMap.containsKey(key_to_inspect)? expSystemMap.get(key_to_inspect).toString(): "");
					
					
				}else{
					key_to_inspect = "Calculate dimension tolerance standard.ODLowerLimitGiti";
					allMap.put("outerdiameter_specification_min", expSystemMap.containsKey(key_to_inspect)? expSystemMap.get(key_to_inspect).toString(): "");
					
					key_to_inspect = "Calculate dimension tolerance standard.ODUpperLimitGiti";
					allMap.put("outerdiameter_specification_max", expSystemMap.containsKey(key_to_inspect)? expSystemMap.get(key_to_inspect).toString(): "");			
					
					key_to_inspect = "Calculate dimension tolerance standard.SWLowerLimitGiti";
					allMap.put("sectionwidth_specification_min", expSystemMap.containsKey(key_to_inspect)? expSystemMap.get(key_to_inspect).toString(): "");
					
					key_to_inspect = "Calculate dimension tolerance standard.SWUpperLimitGiti";
					allMap.put("sectionwidth_specification_max", expSystemMap.containsKey(key_to_inspect)? expSystemMap.get(key_to_inspect).toString(): "");					
				}
			}else{
				if(gt_standard_source.equals("车厂标准")){
					key_to_inspect = "Calculate dimension tolerance standard.ODLowerLimit";
					allMap.put("outerdiameter_specification_min", expSystemMap.containsKey(key_to_inspect)? expSystemMap.get(key_to_inspect).toString(): "");
					
					key_to_inspect = "Calculate dimension tolerance standard.ODUpperLimit";
					allMap.put("outerdiameter_specification_max", expSystemMap.containsKey(key_to_inspect)? expSystemMap.get(key_to_inspect).toString(): "");
					
					key_to_inspect = "Calculate dimension tolerance standard.SWLowerLimit";
					allMap.put("sectionwidth_specification_min", expSystemMap.containsKey(key_to_inspect)? expSystemMap.get(key_to_inspect).toString(): "");
					
					key_to_inspect = "Calculate dimension tolerance standard.SWUpperLimit";
					allMap.put("sectionwidth_specification_max", expSystemMap.containsKey(key_to_inspect)? expSystemMap.get(key_to_inspect).toString(): "");
					
				}else{
					key_to_inspect = "Calculate dimension tolerance standard.ODLowerLimitCalculatedValue";
					allMap.put("outerdiameter_specification_min", expSystemMap.containsKey(key_to_inspect)? expSystemMap.get(key_to_inspect).toString(): "");
					
					key_to_inspect = "Calculate dimension tolerance standard.ODUpperLimitCalculatedValue";
					allMap.put("outerdiameter_specification_max", expSystemMap.containsKey(key_to_inspect)? expSystemMap.get(key_to_inspect).toString(): "");	 	
					
					key_to_inspect = "Calculate dimension tolerance standard.SWLowerLimitCalculatedValue";
					allMap.put("sectionwidth_specification_min", expSystemMap.containsKey(key_to_inspect)? expSystemMap.get(key_to_inspect).toString(): "");
					
					key_to_inspect = "Calculate dimension tolerance standard.SWUpperLimitCalculatedValue";
					allMap.put("sectionwidth_specification_max", expSystemMap.containsKey(key_to_inspect)? expSystemMap.get(key_to_inspect).toString(): "");					
				}			
			}
			
			
			
			String itemID_with_rev = "";
			if(allMap.containsKey("item_id"))
				itemID_with_rev = allMap.get("item_id").toString();
			if(allMap.containsKey("item_revision_id"))
				itemID_with_rev += "/"+allMap.get("item_revision_id").toString();
			
			allMap.put("tire_standard_dimension_spec_edition", itemID_with_rev);			
							
			//------------------------------------------------------------------------
			//------------------------- sidewall & tread -----------------------------
			//------------------------------------------------------------------------
										
			String belt_ply_1B = "UNDEFINED";
			if(allMap.containsKey("Steel belt ply.Belt1B.id")){
				belt_ply_1B = allMap.get("Steel belt ply.Belt1B.id").toString();
				/*
				String val = allMap.get("Steel belt ply.Belt1B.id").toString();													
				String[] arrOfStr = val.split("/");
				if(arrOfStr.length>1) belt_ply_1B = arrOfStr[0].trim();												
				else belt_ply_1B = val;
				
				System.out.println("[itemId]product : "+itemId+",belt_ply_1B: "+belt_ply_1B);
				*/  
			}
			
			String unit_weight_sidewall = "";
			for(ArrayList<String> uW:arr_unitWeight_mbom){
				//System.out.println("[itemId]product : "+itemId+" -> "+uW);
				if((uW.get(0).contains(belt_ply_1B)) && (uW.get(2).toUpperCase().equals("TREATMENT"))){ 
					allMap.put("steel_belt_treatment_code", uW.get(1).toString());													
				}
				if(uW.get(2).toUpperCase().equals("GS RUBBER")){
					allMap.put("gum_sheet_compound", uW.get(1).toString());													
				}										
				if(uW.get(2).toUpperCase().equals("SIDEWALL")){
					//get the child name
					unit_weight_sidewall = uW.get(1).toString();																										
				}					
			}				
			
			String strOut = "";
			TCComponent semiComptProfile = null;
			TCComponentItemRevision semiComptRev 	= null;				
											
			//if no sidewall in the MBOMContents then the child item with child type "Sidewall" in the unitWeight
			String sidewallID	=	"";	
			if(hmap_mbom.containsKey("SIDEWALL")){ 
				//sidewallID = hmap_mbom.get("SIDEWALL").toString();
				sidewallID = hmap_mbom.get("SIDEWALL");
				strOut += "[itemId]product: "+itemId+", MBOM SIDEWALL from MBOMContents: "+sidewallID+"\n";
				//System.out.println("[itemId]product: "+itemId+", MBOM SIDEWALL from MBOMContents: "+sidewallID);
				//icoMap_sidewall = getProfileICOMap(tcQuery_itemID, hmap_mbom.get("SIDEWALL"));
				//icoMap_sidewall = getProfileICOMap(tcQuery_itemID, sidewallID);
											
			}else{
				//get from sidewall assembly from unit weight
				sidewallID = unit_weight_sidewall;
				//icoMap_sidewall = getProfileICOMap(tcQuery_itemID, sidewallID);
				//System.out.println("[itemId]product: "+itemId+", MBOM SIDEWALL from UnitWeight: "+sidewallID);
				strOut += "[itemId]product: "+itemId+", MBOM SIDEWALL from UnitWeight: "+sidewallID+"\n";
			}
			

			if(!CommonTools.isNullorEmpty(sidewallID)){	
				//semiComptProfile = getSemiComptProfile(sidewallID);
				semiComptRev	= TCTools.getSemiCompt(session, sidewallID);
				semiComptProfile = TCTools.getSemiComptProfile(semiComptRev);
				
				if(semiComptProfile != null){
																					
					//get classification map							
					icoMap_sidewall  = TCTools.getICOMap((TCComponentItemRevision)semiComptProfile);	
					
					if(icoMap_sidewall.containsKey("Die No")){
						String val = icoMap_sidewall.get("Die No").toString();
						//String[] arrOfStr = val.split("-");
						//allMap.put("sidewall_die_number", arrOfStr[0].trim());	
						allMap.put("sidewall_die_number", val.trim()); //relates to excelColumn in child of SheetTemplate
					}
					
					//add rim cushion clinch width												
					if(icoMap_sidewall.containsKey("w_RC")){
						String clinch_width = icoMap_sidewall.get("w_RC").toString();
						if(CommonTools.isNullorEmpty(clinch_width))
							clinch_width = icoMap_sidewall.get("w_RC_Black").toString();
								
						allMap.put("rim_cushion_clinch_width", clinch_width);	
					}	
					
					//save sidewall name
					if(allMap.containsKey("Select sidewall.BlackRubber(Non-WhiteSide)Code")){
						String val = allMap.get("Select sidewall.BlackRubber(Non-WhiteSide)Code").toString();
						icoMap_sidewall.put("Select sidewall.BlackRubber(Non-WhiteSide)Code", val);															
					}
					
					//save sidewall type
					String ics_subclass_name = semiComptProfile.getTCProperty("ics_subclass_name").toString();
					icoMap_sidewall.put("sidewall_dtype",ics_subclass_name);	
					
					//save sidewall itemid
					icoMap_sidewall.put("sidewall_itemID",sidewallID);
					
				}else System.out.println("SemiCompt MfgResourceRevision for sidewallID - "+sidewallID+" is NULL");	
			}
							
			String treadID = hmap_mbom.get("TREAD");
			
			if(!CommonTools.isNullorEmpty(treadID)){					
			
				semiComptRev = TCTools.getSemiCompt(session, treadID);
				semiComptProfile = TCTools.getSemiComptProfile(semiComptRev);	

				if(semiComptProfile != null){
																
					//Map<String,String> icoMap_tread = getICOMap((TCComponentItemRevision)semiComptProfile);	
					icoMap_tread = TCTools.getICOMap((TCComponentItemRevision)semiComptProfile);	
					
					if(icoMap_tread.containsKey("Die No")){
						String val = icoMap_tread.get("Die No").toString();
						//String[] arrOfStr = val.split("-");
						//allMap.put("die_number", arrOfStr[0].trim());
						allMap.put("die_number", val.trim());
					}											
					if(icoMap_tread.containsKey("h_TUC")){
						allMap.put("under_tread_gauge", icoMap_tread.get("h_TUC").toString());
					}	
					if(icoMap_tread.containsKey("Crown Width")){
						allMap.put("crown_width", icoMap_tread.get("Crown Width").toString());
					}	
					
					//save tread name
					if(allMap.containsKey("Select tread.TreadComponentCode")){
						String val = allMap.get("Select tread.TreadComponentCode").toString();
						icoMap_tread.put("Select tread.TreadComponentCode", val);												
					}
																		
					//save tread type
					String ics_subclass_name = semiComptProfile.getTCProperty("ics_subclass_name").toString();
					icoMap_tread.put("tread_dtype", ics_subclass_name);
					
					//save tread itemid
					icoMap_tread.put("tread_itemID",treadID);						
					
				}else System.out.println("SemiCompt MfgResourceRevision for treadID - "+treadID+" is NULL");
				
			}else System.out.println("treadID for itemID "+itemId+" is NULL");
			
			if(debug) System.out.println("strOut: "+strOut);
			//-------------------------------------------------------------------------------------------------
							
			//building drum type											
			if(allMap.containsKey("Building drum.Flange.FlangeType")){
				String val = allMap.get("Building drum.Flange.FlangeType").toString();
				if(val.contains("A")) allMap.put("building_drum_type", "A/TIPIS");												
				else if(val.contains("B")) allMap.put("building_drum_type", "B/TEBAL");												
			}
			
			//4.BuildingMC <-- item_id
			if(allMap.containsKey("item_id")){
				String val = allMap.get("item_id").toString();																									
				val = val.replaceAll("\\(.*?\\)",""); //erase (T) if exist
				
			  Matcher m  = regExp1.matcher(val);																										
				if (m.find()){													
					if (m.group(0).indexOf("V") != -1?true:false) allMap.put("building_mc", "VMI");
					else if (m.group(0).indexOf("X") != -1?true:false) allMap.put("building_mc", "EXIUM/SAFERUN");
					else  allMap.put("building_mc", "YRC");
				}																																																											
			}
			
			//join single load - dual load index
			if(allMap.containsKey("Single Load Index")){
				String val = allMap.get("Single Load Index").toString();
				if (allMap.containsKey("Dual Load Index")){
					String val1 = allMap.get("Dual Load Index").toString();
					if (!CommonTools.isNullorEmpty(val1)) val = val + " / " + val1; 
				}													
				allMap.put("load_index", val);
			}
			
			
			//tire_construction_tire_construction
			String tc_ply = "", tc_steel = "",  tc_jointless = "", tc_cos_soc 	= "";
			if(allMap.containsKey("Ply.SidewallStructure"))
				tc_ply = allMap.get("Ply.SidewallStructure").toString();
			if(allMap.containsKey("Steel belt ply.BeltStructure"))
				tc_steel = allMap.get("Steel belt ply.BeltStructure").toString();
			if(allMap.containsKey("Cap ply.ClassifyCapPlyStructure"))
				tc_jointless = allMap.get("Cap ply.ClassifyCapPlyStructure").toString();
			if(allMap.containsKey("Select sidewall.BuildingType"))
				tc_cos_soc = allMap.get("Select sidewall.BuildingType").toString();
			allMap.put("tire_construction_tire_construction",tc_ply+tc_steel+"+"+tc_jointless+"."+tc_cos_soc);
			
			//set box bead code or single wire code, box bead wire dia or single wire dia
			if(allMap.containsKey("Select bead ring winding.BeadWireLayer")){
				String val1  = allMap.get("Select bead ring winding.BeadWireLayer").toString();
				String val2  = allMap.get("Select bead ring winding.BeadWireStrand").toString();
				String val3 = "";
				String val4 = "";
				
				boolean LayerStrand_areZero = false; 
				if (val1.equals("0") && val2.equals("0")){
					LayerStrand_areZero = true;
					allMap.put("Select bead ring winding.BeadWireLayer", ""); //replace value
					allMap.put("Select bead ring winding.BeadWireStrand", "");//replace value
				}
				
				if(allMap.containsKey("Select bead ring winding.BeadRingWinding.id")){
					val3 = allMap.get("Select bead ring winding.BeadRingWinding.id").toString();
					//String[] arrOfStr = val3.split("/");
					//if(arrOfStr.length>1) val3 = arrOfStr[0].trim();																								 													
				}
																																																													
				if(allMap.containsKey("Select bead ring winding.BeadWireSize"))
					val4 = allMap.get("Select bead ring winding.BeadWireSize").toString();																																												
				
				if(!CommonTools.isNullorEmpty(val3)){  
					if (LayerStrand_areZero) allMap.put("bead_bundle_singlewire_code", val3);
					else allMap.put("bead_bundle_box_bead_code", val3);
				}		
				if(!CommonTools.isNullorEmpty(val4)){
					if (LayerStrand_areZero) allMap.put("bead_bundle_singlewire_wire_dia", val4);
					else allMap.put("bead_bundle_box_bead_wire_dia", val4);
				}																																																	
			}
			
			//tuh1/tuh2
			if(allMap.containsKey("Ply.Turn_UpHeight_1P")){
				String val  = allMap.get("Ply.Turn_UpHeight_1P").toString();
				if (allMap.containsKey("Ply.Turn_UpHeight_2P")){
					String val1 = allMap.get("Ply.Turn_UpHeight_2P").toString();
					if (!CommonTools.isNullorEmpty(val1)) val = val + " / " + val1; 
				}
				allMap.put("tuh1_tuh2", val);
			}
			
			//(ply compound 2) is equal to (ply compound 1)
			if(allMap.containsKey("Ply.NonEPSCarcassPly2P.id")){
				String val  = allMap.get("Ply.NonEPSCarcassPly2P.id").toString();
				if(allMap.containsKey("Ply.CarcassCordCOMPDCode")){
					String val1 = allMap.get("Ply.CarcassCordCOMPDCode").toString();
					if ((!CommonTools.isNullorEmpty(val)) && (!CommonTools.isNullorEmpty(val1))){
						allMap.put("ply2_compd_code", val1);
					}													
				}												
			}
			
			//(ply compound 3) is equal to (ply compound 1)
			if(allMap.containsKey("Ply.NonEPSCarcassPly3P.id")){
				String val  = allMap.get("Ply.NonEPSCarcassPly3P.id").toString();
				if(allMap.containsKey("Ply.CarcassCordCOMPDCode")){
					String val1 = allMap.get("Ply.CarcassCordCOMPDCode").toString();
					if ((!CommonTools.isNullorEmpty(val)) && (!CommonTools.isNullorEmpty(val1))){
						allMap.put("ply3_compd_code", val1);
					}													
				}												
			}											
			
			
			//fill in reinforce width and gauge
			//it is either nylon reinforce or rubber reinforce
			String reinforce_code = "", reinforce_width = "", reinforce_gauge = "";
			String reinforce_code_rubber = allMap.get("Reinforcement.RubberReinforcement.id") == null ? null: allMap.get("Reinforcement.RubberReinforcement.id").toString();
			
			if (!CommonTools.isNullorEmpty(reinforce_code_rubber)){
				//development removal has been done in the beginning
				reinforce_code = reinforce_code_rubber;
				//System.out.println("'--"+itemId+" is using rubber reinforce: "+reinforce_code);
				
				if(allMap.containsKey("Reinforcement.RubberReinforcement.Width"))
					reinforce_width = allMap.get("Reinforcement.RubberReinforcement.Width").toString();
				
				if(allMap.containsKey("Reinforcement.RubberReinforcement.Gauge"))
					reinforce_gauge = allMap.get("Reinforcement.RubberReinforcement.Gauge").toString();
			}
			
			String reinforce_code_nylon = allMap.get("Reinforcement.NylonReinforcement.id") == null ? null: allMap.get("Reinforcement.NylonReinforcement.id").toString();
			if (!CommonTools.isNullorEmpty(reinforce_code_nylon)){
				reinforce_code = reinforce_code_nylon;
				//System.out.println("'--"+itemId+" is using nylon reinforce: "+reinforce_code);
				
				if(allMap.containsKey("Reinforcement.NylonReinforcement.Width"))
					reinforce_width = allMap.get("Reinforcement.NylonReinforcement.Width").toString();
				
				if(allMap.containsKey("Reinforcement.NylonReinforcement.Gauge"))				
					reinforce_gauge = allMap.get("Reinforcement.NylonReinforcement.Gauge").toString();
			}
			
			if(!CommonTools.isNullorEmpty(reinforce_code_rubber) && (!CommonTools.isNullorEmpty(reinforce_code_nylon))){
				System.out.println("[WARNING]BOTH Nylon Reinforce and Rubber Reinforce exists!!");
			}
			
			allMap.put("reinforce_code", reinforce_code);
			allMap.put("reinforce_width", reinforce_width);
			allMap.put("reinforce_gauge", reinforce_gauge);
			
			/*
			if(allMap.containsKey("Reinforcement.ReinforceAssembly.id")){
				String val  = allMap.get("Reinforcement.ReinforceAssembly.id").toString();
				if (!CommonTools.isNullorEmpty(val)){
					String val1 = "";
					if(allMap.containsKey("Reinforcement.RubberReinforcement.Width")){
						val1 = allMap.get("Reinforcement.RubberReinforcement.Width").toString();
						if (!CommonTools.isNullorEmpty(val1)){
							allMap.put("reinforce_width", val1);
						}
					}else if (allMap.containsKey("Reinforcement.NylonReinforcement.Width")){
						val1 = allMap.get("Reinforcement.NylonReinforcement.Width").toString();
						if (!CommonTools.isNullorEmpty(val1)){
							allMap.put("reinforce_width", val1);
						}														
					}
					
					if(allMap.containsKey("Reinforcement.RubberReinforcement.Gauge")){
						val1 = allMap.get("Reinforcement.RubberReinforcement.Gauge").toString();
						if (!CommonTools.isNullorEmpty(val1)){
							allMap.put("reinforce_gauge", val1);
						}
					}else if (allMap.containsKey("Reinforcement.NylonReinforcement.Gauge")){
						val1 = allMap.get("Reinforcement.NylonReinforcement.Gauge").toString();
						if (!CommonTools.isNullorEmpty(val1)){
							allMap.put("reinforce_gauge", val1);
						}														
					}																										
				}																																				
			}*/											
			
			try{
				//steel belt direction
				if(allMap.containsKey("Steel belt ply.BeltDirection_1B")){
					/*
					int idx = allMap.get("Steel belt ply.BeltDirection_1B").indexOf('\\');
					System.out.println("[itemId]product: "+itemId+" index backward slash: "+idx);
					if (allMap.get("Steel belt ply.BeltDirection_1B").contains("/")){
						System.out.println("[itemId]product first try: "+itemId+" contains forward slash");
						//allMap.put("steel_belt_direction", "LAY RIGHT");
					}else if (allMap.get("Steel belt ply.BeltDirection_1B").contains("\\")){
						System.out.println("[itemId]product first try: "+itemId+" contains backward slash");
						//allMap.put("steel_belt_direction", "LAY LEFT");
					}*/
					
					if(allMap.containsKey("Steel belt ply.BeltDirection_1B")){												
						String val  = allMap.get("Steel belt ply.BeltDirection_1B").toString();
						if (val.contains("/")){
							//System.out.println("[itemId]product second try: "+itemId+" contains forward slash");
							allMap.put("steel_belt_direction", "LAY RIGHT");
						}else if (val.contains("\\")){
							//System.out.println("[itemId]product second try: "+itemId+" contains backward slash");														
							allMap.put("steel_belt_direction", "LAY LEFT");
						}													
					}												
				}
			}catch (Exception e){
				e.printStackTrace();
				System.out.println("ERROR BELT DIRECTION");
			}
																		
			//steel belt1 gauge, angle and compound
			//also TREATMENT CODE for MBOM unitWeight
			if(allMap.containsKey("Steel belt ply.Belt1B.id")){																																													
				if (allMap.containsKey("Steel belt ply.BeltThickness")){
					String val1  = allMap.get("Steel belt ply.BeltThickness").toString();
					if (!CommonTools.isNullorEmpty(val1)) 
						allMap.put("steel_belt1_gauge", val1);											
				}
																
				if (allMap.containsKey("Steel belt ply.BeltAngle")){
					String val1  = allMap.get("Steel belt ply.BeltAngle").toString();												
					if (!CommonTools.isNullorEmpty(val1))
						allMap.put("steel_belt1_angle", val1);																		
				}

				if (allMap.containsKey("Steel belt ply.BeltCOMPDCode")){
					String val1  = allMap.get("Steel belt ply.BeltCOMPDCode").toString();
					if (!CommonTools.isNullorEmpty(val1))
						allMap.put("steel_belt1_compound", val1);
				}																								
			}
			
			//steel belt2 gauge, angle and compound
			if(allMap.containsKey("Steel belt ply.Belt2B.id")){
				if (allMap.containsKey("Steel belt ply.BeltThickness")){
					String val1  = allMap.get("Steel belt ply.BeltThickness").toString();
					if (!CommonTools.isNullorEmpty(val1))
						allMap.put("steel_belt2_gauge", val1);
				}
																
				if (allMap.containsKey("Steel belt ply.BeltAngle")){
					String val1  = allMap.get("Steel belt ply.BeltAngle").toString();
					if (!CommonTools.isNullorEmpty(val1))
						allMap.put("steel_belt2_angle", val1);
				}

				if (allMap.containsKey("Steel belt ply.BeltCOMPDCode")){
					String val1  = allMap.get("Steel belt ply.BeltCOMPDCode").toString();
					if (!CommonTools.isNullorEmpty(val1))
						allMap.put("steel_belt2_compound", val1);
				}																																														
			}
			
			//----------------------------------------------------------------------------- 
			//---------------------------------- GUM SHEET 2 ------------------------------ 
			//------------------------------------------------------------------------------ 
			if(allMap.containsKey("Steel belt ply.Have2BGS")){
					String val  = allMap.get("Steel belt ply.Have2BGS").toString();
					//System.out.println("["+itemId+"] Have2BGS: "+val);
					if(val.equalsIgnoreCase("Yes")){
							String val1 = "", val2 = "",val3 = "",val4 = "";
							if (allMap.containsKey("Steel belt ply.GSCode")){
								val1  = allMap.get("Steel belt ply.GSCode").toString();	
								if(!CommonTools.isNullorEmpty(val1)) allMap.put("gs2_code", val1);		
							}						
							if (allMap.containsKey("Steel belt ply.GSWidth")){
								val2  = allMap.get("Steel belt ply.GSWidth").toString();	
								if(!CommonTools.isNullorEmpty(val2)) allMap.put("gs2_width", val2);		
							}			
							if (allMap.containsKey("Steel belt ply.GSThickness")){
								val3  = allMap.get("Steel belt ply.GSThickness").toString();	
								if(!CommonTools.isNullorEmpty(val3)) allMap.put("gs2_gauge", val3);		
							}			
							if (allMap.containsKey("gum_sheet_compound")){
								val4  = allMap.get("gum_sheet_compound").toString();	
								if(!CommonTools.isNullorEmpty(val4)) allMap.put("gs2_compound", val4);		
							}									
					}
			} 				
			 
			//nylon width
			if(allMap.containsKey("Cap ply.CapPlyPartsWidth")){
				String val  = allMap.get("Cap ply.CapPlyPartsWidth").toString();
				if(allMap.containsKey("Cap ply.NumberOfTurns")){
					val = val + "\u00D7" + allMap.get("Cap ply.NumberOfTurns").toString();
				}
				allMap.put("fullcover_nf_width", val);
			}
			
			//nylon-jointless
			//Cap ply.CapPlyStructureExpression
			if(allMap.containsKey("Cap ply.CapPlyStructureExpression")){
				String val  = allMap.get("Cap ply.CapPlyStructureExpression").toString();
				//Character fullcover_type = Character.toUpperCase(val.charAt(1));
				//System.out.println("["+itemId+"] output: "+ val + ",fullcover_type: "+fullcover_type);

				String val1 = "", val2 = "",val3 = "",val4 = "";
				if (allMap.containsKey("Cap ply.CapPlyWidthEdge")){
					val1  = allMap.get("Cap ply.CapPlyWidthEdge").toString();	
					//if jointless type 1JF then JE width should be '-'
					if(!val.equals("1JF"))
						allMap.put("fullcover_jf_je_width", val1);													
				}
				if (allMap.containsKey("Cap ply.CapPlyWidthFull")){
					val2  = allMap.get("Cap ply.CapPlyWidthFull").toString();	
					allMap.put("fullcover_jf_total_width", val2);
				}																								
				if (allMap.containsKey("Cap ply.CapPlyGauge")){
					val3  = allMap.get("Cap ply.CapPlyGauge").toString();	
					allMap.put("fullcover_nf_gauge", val3);
					allMap.put("fullcover_jf_gauge", val3);
				}
				if (allMap.containsKey("Cap ply.CapPlyRubberCode")){
					val4  = allMap.get("Cap ply.CapPlyRubberCode").toString();
					allMap.put("fullcover_nf_compound", val4);
					allMap.put("fullcover_jf_compound", val4);
				}												
								
			}
			
			//antenna existence
			if(allMap.containsKey("PCR_antenna")){
				String val  = allMap.get("PCR_antenna").toString();
				if(!CommonTools.isNullorEmpty(val)){
					double val_d = Double.parseDouble(val);
					if(val_d > 0.01) allMap.put("cap_tread_antenna", "YES");														
					else allMap.put("cap_tread_antenna", "NO");
					
				}else allMap.put("cap_tread_antenna", "NO");													
			}
			
			//curing marking
			//--check if it uses common-green
			String common_tread_code = allMap.get("Select tread.CommonTreadCode");
			String color_line_lower_mold = null;
			if(!CommonTools.isNullorEmpty(common_tread_code)){
				
				TCComponentItemRevision common_semicompt = TCTools.getSemiCompt(session, common_tread_code);
				
				Map<String,String> tread_classification = TCTools.getICOMap(common_semicompt);
								
				color_line_lower_mold = tread_classification.get("Color Line: Lower Mold");
			}
			
			if(!CommonTools.isNullorEmpty(color_line_lower_mold)){
				allMap.put("curing_marking", color_line_lower_mold);
				
			}else{ //in case Color Line: Lower Mold of common tread is empty then use its own data
				
				if(allMap.containsKey("Curing condition.ColorLineLowerMold")){
					String val  = allMap.get("Curing condition.ColorLineLowerMold").toString();												

					if(!CommonTools.isNullorEmpty(val)) allMap.put("curing_marking", val);																										
				}					
			}										
			
			//extract bladder info only
			if(allMap.containsKey("Curing condition.CuringBladder.id")){
				String val  = allMap.get("Curing condition.CuringBladder.id").toString();
				Matcher m  = regExp2.matcher(val);	
				if (m.find())	
					allMap.put("Curing condition.CuringBladder.id",m.group(0));																																						
			}		
			
			//bec setting
			if(allMap.containsKey("Select sidewall.SidewallSettingLineAdjustedValue")){
				String val  = allMap.get("Select sidewall.SidewallSettingLineAdjustedValue").toString();
				if(!CommonTools.isNullorEmpty(val)) allMap.put("bec_setting",val);														
				else{
					val  = allMap.get("Select sidewall.BECSetingLineAdjustedValue").toString();
					allMap.put("bec_setting",val);
				}
			}											
			
			//----------------------------------------------------------------------------------------
			//---------------------------------- innerliner ------------------------------------------
			//----------------------------------------------------------------------------------------
			
			//tubeless code
			String innerliner_non_eps_val = "";
			String innerliner_non_onestep_val = "";
			if(allMap.containsKey("Inner liner pre-assembly.MATERIAL_NON_EPS.AirImperviousLiner")){
				innerliner_non_eps_val  = allMap.get("Inner liner pre-assembly.MATERIAL_NON_EPS.AirImperviousLiner").toString();
			}		
			if(allMap.containsKey("Inner liner pre-assembly.MATERIAL_NON_ONESTEP.AirImperviousLiner")){
				innerliner_non_onestep_val  = allMap.get("Inner liner pre-assembly.MATERIAL_NON_ONESTEP.AirImperviousLiner").toString();
			}											
			if (!CommonTools.isNullorEmpty(innerliner_non_eps_val)) allMap.put("Innerliner_tubeless_code",innerliner_non_eps_val);	
			else allMap.put("Innerliner_tubeless_code",innerliner_non_onestep_val);		
			
			//tubeless width
			innerliner_non_eps_val = ""; innerliner_non_onestep_val = "";
			if(allMap.containsKey("Inner liner pre-assembly.MATERIAL_NON_EPS.AirImperviousLinerWidth")){
				innerliner_non_eps_val  = allMap.get("Inner liner pre-assembly.MATERIAL_NON_EPS.AirImperviousLinerWidth").toString();
			}		
			if(allMap.containsKey("Inner liner pre-assembly.MATERIAL_NON_ONESTEP.AirImperviousLinerWidth")){
				innerliner_non_onestep_val  = allMap.get("Inner liner pre-assembly.MATERIAL_NON_ONESTEP.AirImperviousLinerWidth").toString();
			}											
			if (!CommonTools.isNullorEmpty(innerliner_non_eps_val)) allMap.put("Innerliner_tubeless_width",innerliner_non_eps_val);	
			else allMap.put("Innerliner_tubeless_width",innerliner_non_onestep_val);			
			
			//tubeless gauge
			innerliner_non_eps_val = ""; innerliner_non_onestep_val = "";
			if(allMap.containsKey("Inner liner pre-assembly.MATERIAL_NON_EPS.AirImperviousLinerGauge")){
				innerliner_non_eps_val  = allMap.get("Inner liner pre-assembly.MATERIAL_NON_EPS.AirImperviousLinerGauge").toString();
			}		
			if(allMap.containsKey("Inner liner pre-assembly.MATERIAL_NON_ONESTEP.AirImperviousLinerGauge")){
				innerliner_non_onestep_val  = allMap.get("Inner liner pre-assembly.MATERIAL_NON_ONESTEP.AirImperviousLinerGauge").toString();
			}											
			if (!CommonTools.isNullorEmpty(innerliner_non_eps_val)) allMap.put("Innerliner_tubeless_gauge",innerliner_non_eps_val);	
			else allMap.put("Innerliner_tubeless_gauge",innerliner_non_onestep_val);											
			
			//squeegee code
			innerliner_non_eps_val = ""; innerliner_non_onestep_val = "";
			if(allMap.containsKey("Inner liner pre-assembly.MATERIAL_NON_EPS.Insulation")){
				innerliner_non_eps_val  = allMap.get("Inner liner pre-assembly.MATERIAL_NON_EPS.Insulation").toString();
			}		
			if(allMap.containsKey("Inner liner pre-assembly.MATERIAL_NON_ONESTEP.Insulation")){
				innerliner_non_onestep_val  = allMap.get("Inner liner pre-assembly.MATERIAL_NON_ONESTEP.Insulation").toString();
			}											
			if (!CommonTools.isNullorEmpty(innerliner_non_eps_val)) allMap.put("Innerliner_squeegee_code",innerliner_non_eps_val);	
			else allMap.put("Innerliner_squeegee_code",innerliner_non_onestep_val);
			
			//squeegee width
			innerliner_non_eps_val = ""; innerliner_non_onestep_val = "";
			if(allMap.containsKey("Inner liner pre-assembly.MATERIAL_NON_EPS.InsulationWidth")){
				innerliner_non_eps_val  = allMap.get("Inner liner pre-assembly.MATERIAL_NON_EPS.InsulationWidth").toString();
			}		
			if(allMap.containsKey("Inner liner pre-assembly.MATERIAL_NON_ONESTEP.InsulationWidth")){
				innerliner_non_onestep_val  = allMap.get("Inner liner pre-assembly.MATERIAL_NON_ONESTEP.InsulationWidth").toString();
			}											
			if (!CommonTools.isNullorEmpty(innerliner_non_eps_val)) allMap.put("Innerliner_squeegee_width",innerliner_non_eps_val);	
			else allMap.put("Innerliner_squeegee_width",innerliner_non_onestep_val);
			
			//squeegee gauge
			/*		
			innerliner_non_eps_val = ""; innerliner_non_onestep_val = "";
			if(allMap.containsKey("Inner liner pre-assembly.MATERIAL_NON_EPS.InsulationGauge")){
				innerliner_non_eps_val  = allMap.get("Inner liner pre-assembly.MATERIAL_NON_EPS.InsulationGauge").toString();
			}		
			if(allMap.containsKey("Inner liner pre-assembly.MATERIAL_NON_ONESTEP.InsulationGauge")){
				innerliner_non_onestep_val  = allMap.get("Inner liner pre-assembly.MATERIAL_NON_ONESTEP.InsulationGauge").toString();
			}			
			
			if (!CommonTools.isNullorEmpty(innerliner_non_eps_val)) allMap.put("Innerliner_squeegee_gauge",innerliner_non_eps_val);	
			else allMap.put("Innerliner_squeegee_gauge",innerliner_non_onestep_val);	*/
			
			if(allMap.containsKey("Inner liner pre-assembly.SQUEEGEEThickness")){
				String val  = allMap.get("Inner liner pre-assembly.SQUEEGEEThickness").toString();												
				if(!CommonTools.isNullorEmpty(val)) allMap.put("Innerliner_squeegee_gauge", val);																										
			}		
			
			//chafer assembly code
			innerliner_non_eps_val = ""; innerliner_non_onestep_val = "";
			if(allMap.containsKey("Inner liner pre-assembly.MATERIAL_NON_EPS.id")){
				innerliner_non_eps_val  = allMap.get("Inner liner pre-assembly.MATERIAL_NON_EPS.id").toString();
			}		
			if(allMap.containsKey("Inner liner pre-assembly.MATERIAL_NON_ONESTEP.id")){
				innerliner_non_onestep_val  = allMap.get("Inner liner pre-assembly.MATERIAL_NON_ONESTEP.id").toString();
			}					
			if (!CommonTools.isNullorEmpty(innerliner_non_eps_val)) allMap.put("Innerliner_chaffer_assembly_code",innerliner_non_eps_val);	
			else allMap.put("Innerliner_chaffer_assembly_code",innerliner_non_onestep_val);											
														
			//chafer assembly width
			innerliner_non_eps_val = ""; innerliner_non_onestep_val = "";
			if(allMap.containsKey("Inner liner pre-assembly.MATERIAL_NON_EPS.OverallWidth")){
				innerliner_non_eps_val  = allMap.get("Inner liner pre-assembly.MATERIAL_NON_EPS.OverallWidth").toString();
			}		
			if(allMap.containsKey("Inner liner pre-assembly.MATERIAL_NON_ONESTEP.OverallWidth")){
				innerliner_non_onestep_val  = allMap.get("Inner liner pre-assembly.MATERIAL_NON_ONESTEP.OverallWidth").toString();
			}											
			if (!CommonTools.isNullorEmpty(innerliner_non_eps_val)) allMap.put("Innerliner_chaffer_assembly_width",innerliner_non_eps_val);	
			else allMap.put("Innerliner_chaffer_assembly_width",innerliner_non_onestep_val);	
			
			//chafer, if chafer code is empty then its type, width, gauge, and compound should also be empty																					
			if(allMap.containsKey("Inner liner pre-assembly.MATERIAL_NON_EPS.Chafer/RCS")){
				
				//chafer code
				String val  = allMap.get("Inner liner pre-assembly.MATERIAL_NON_EPS.Chafer/RCS").toString();
				if(CommonTools.isNullorEmpty(val))
					val = allMap.get("Inner liner pre-assembly.MATERIAL_NON_ONESTEP.Chafer/RCS").toString();

				//if code is still empty, unfounded items will be empty
				if(!CommonTools.isNullorEmpty(val)){
					
					//get compound													
					if(allMap.containsKey("Inner liner pre-assembly.ChaferOrRCSRubber")){
						String chaffer_compound  = allMap.get("Inner liner pre-assembly.ChaferOrRCSRubber").toString();
						allMap.put("Innerliner_chaffer_compound",chaffer_compound);
								
						//chafer type based on compound
						if(chaffer_compound.toUpperCase().contains("DZ355")){
							allMap.put("inner_liner_chaffer_type","RUBBER CHAFER"); 
						}else if(chaffer_compound.toUpperCase().contains("DZ075")){
							allMap.put("inner_liner_chaffer_type","NYLON CHAFER"); 
						}															
					}													
					
					//chafer width
					if(allMap.containsKey("Inner liner pre-assembly.ChaferOrRCSWidth"))
						allMap.put("Innerliner_chaffer_width", allMap.get("Inner liner pre-assembly.ChaferOrRCSWidth").toString());
					
					//chafer gauge
					if(allMap.containsKey("Inner liner pre-assembly.ChaferOrRCSThickness"))
						allMap.put("Innerliner_chaffer_gauge", allMap.get("Inner liner pre-assembly.ChaferOrRCSThickness").toString());													
				}													
			}		
			
			//bundled data map
			bundleAllMap.put(mainData, allMap);
			
			//__future__
			bundleAllMap.put(treadData, icoMap_sidewall); 
			bundleAllMap.put(sidewallData, icoMap_tread);
			
			
			return bundleAllMap;			
		}	
		
	 
	private Object[] getExpertMapIncludeSidewallTread(File[] expFiles) throws IOException {

			HashMap<Object, Object> stepMap = new HashMap<Object, Object>();
			HashMap<Object, ArrayList<Object>> selectMap = new HashMap<Object, ArrayList<Object>>();
			String json = "";
			
			String MBOM_main_key = "Generate MBOM";
			HashMap<String, String> hmap_mbom_contents = new HashMap<String, String>();
			ArrayList<ArrayList<String>> arr_unit_weights = new ArrayList<ArrayList<String>>();				
			
			//boolean debug = true;
			for (File expFile : expFiles) {
				try{
					
					FileInputStream fis = new FileInputStream(expFile);
					InputStreamReader isr = new InputStreamReader(fis, "GBK");
					BufferedReader jsReader = new BufferedReader(isr);
					json = jsReader.readLine();
					JSONObject steps = JSONObject.fromObject(json);
					
					//get MBOM data
					if (steps.has(MBOM_main_key)){
						//System.out.println("key"+MBOM_main_key+" in "+expFile.getName()+" - EXIST");	
												
						JSONObject generateMBOM = JSONObject.fromObject(steps.get("Generate MBOM"));		
						//String weight = (String) generateMBOM.getString("OverallWeight");
						//System.out.println("OverallWeight: "+weight);				
						
						//get SIDEWALL and TREAD names
						if(generateMBOM.has("MBOMContents") && generateMBOM.has("UnitWeight")){
							
							JSONArray mbom_contents = JSONArray.fromObject(generateMBOM.get("MBOMContents"));		

							for(int i=0;i<mbom_contents.size();i++){
								JSONObject mbom_content = mbom_contents.getJSONObject(i);
								String id = (String) mbom_content.getString("id");
								String parts_name = (String) mbom_content.getString("PartsName");			
								//System.out.println("mbom_contents["+i+"]id="+id+",PartsName="+parts_name);	
								if("SIDEWALL".equals(parts_name.toUpperCase())){
									String[] arrOfStr = id.split("/");
									if(arrOfStr.length>1) hmap_mbom_contents.put("SIDEWALL", arrOfStr[0].trim()); 
									
								} else if("TREAD".equals(parts_name.toUpperCase())){
									String[] arrOfStr = id.split("/");
									if(arrOfStr.length>1) hmap_mbom_contents.put("TREAD", arrOfStr[0].trim()); 
								} 
								
							}		
													
							JSONArray unit_weights = JSONArray.fromObject(generateMBOM.get("UnitWeight"));		
							//System.out.println("[1621]unit_weights length :"+unit_weights.size());	
							//System.out.println("-----------------------\n");
														
							for(int i=0;i<unit_weights.size();i++){
								JSONObject unit_weight  = unit_weights.getJSONObject(i);
								//try{
									String parent_item 	    = (String) unit_weight.getString("ParentItem");
									String child_item 			= (String) unit_weight.getString("ChildItem");			
									String child_item_type 	= (String) unit_weight.getString("ChildItemType");			
									//System.out.println("unit_weights["+i+"]parent_item="+parent_item+",child_item="+child_item+",child_item_type="+child_item_type);	
									arr_unit_weights.add(new ArrayList<String>(Arrays.asList(parent_item,child_item,child_item_type)));										
								//}catch (Exception e){
								//	System.out.println("Probably ParentItem, ChildItem, ChildItemType are NOT EXIST in"+expFile.getName());
								//}			
							}																					
						}else {System.out.println("either key MBOMContents or UnitWeight NOT EXIST in "+expFile.getName());}
													
					}
 
				
					for (Object step : steps.keySet()) {
						JSONObject params = JSONObject.fromObject(steps.get(step));
						for (Object param : params.keySet()) {
														
							if (stepMap.get(step + "." + param) == null)
								stepMap.put(step + "." + param, params.get(param));

							// Pre-Packing Selected Element
							if (params.get(param).toString().startsWith("{")) {
								JSONObject selected = JSONObject.fromObject(params.get(param));
								
								ArrayList<Object> uids = new ArrayList<Object>(); 
								String key = "";
								
								for (Object selkey : selected.keySet()) {
									if (selected.get(selkey).equals("uid")) {
										key = step + "." + param + "." + selected.get(selkey);
										
										uids.add(selkey);
										
										//System.out.println("[704]key->selkey:"+ key+" ->["+selkey+"]");
										//if (selectMap.get(key) == null) {
										//	selectMap.put(key, selkey);
										//}
									}
								}
								
								if(!key.equals(""))
									selectMap.put(key, uids);
								
							}
						}
					}
										
																				
					//extract SELECTED data
					for (Object step : steps.keySet()) {
						JSONObject params = JSONObject.fromObject(steps.get(step));
						
						for (Object param : params.keySet()) {
							if (!params.get(param).toString().startsWith("[")) {
								continue;
							}
							
							JSONArray table = params.getJSONArray(param.toString());
							if (table.size() < 1) {
								continue;
							}
							
							//only looking for [{},{},..]
							
							//get array value
							ArrayList<Object> uids = selectMap.get(step + "." + param + ".selection.uid");
							
							if(uids == null || uids.isEmpty()) continue; 
							
							// Packing Selected Table Row
							for(int j=0; j<uids.size();j++){
								String selectUID = (String)uids.get(j);
								
								boolean foundInTable = false;
								for(int jj=0;jj<table.size();jj++){
									if(foundInTable) break;
									
									if (selectUID != null && table.get(jj).toString().contains(selectUID)) {
										JSONObject tableparams = JSONObject.fromObject(table.get(jj));
										
										foundInTable = true;
										for (Object tableparam : tableparams.keySet()) {
											String key = step + "." + param + "." + tableparam + ( uids.size() > 1 ? j : "" );
											if (stepMap.get(key) == null) {
												stepMap.put(key, tableparams.get(tableparam));
											}
										}
									}
								}
								
							}
							
						}
					}
									
				}catch (Exception e){						
					System.out.println("Pass:"+expFile.getName()+", error message: "+e);
				}
			}
			
			return new Object[]{stepMap, hmap_mbom_contents, arr_unit_weights};
		}	
		
	 
	private Map<String, String> getItemRevisionMPCData(TCComponentItemRevision productrevision,
														String[] ArrMaterialDistrib,
														String[] ArrProperties,
														String[] ArrClassifications,
														String[] ArrAdds) throws TCException {

			//data output
			Map<String,String> allMap	= new HashMap<String,String>(); 
			
			try{
				//get classification data
				Map<String,String> icoMap = TCTools.getICOMapWithSearch(productrevision,ArrClassifications);
				//Map<String,String> icoMap = getICOMap(prodRev); 

				//get material distribution data, as the data is directly extracted from properties
				//therefore we can not do some process in between
				Map<String,String> matDistribMap = TCTools.getMatDistribMap(productrevision); 

				//String itemId = prodRev.getTCProperty("item_id").toString();
				//System.out.println("[getItemRevisionData]product item ID: "+itemId);

				//collect data to allMap -----------------------------------------																																
				for(String key: ArrProperties){							
					try{
						String val = productrevision.getTCProperty(key).toString();
						allMap.put(key, val);																										
					}catch (Exception e){
						e.printStackTrace();
						System.out.println("[getItemRevisionMPCData]THE FOLLOWING KEY IN TC-PROPERTY IS NOT EXIST: "+key);
					}
				}

				for(String key: ArrMaterialDistrib){
					if (matDistribMap.containsKey(key)){
						String val = matDistribMap.get(key).toString();
						allMap.put(key, val);
					}													
				}			

				for(String key: ArrClassifications){
					if (icoMap.containsKey(key)){
						String val = icoMap.get(key).toString();
						allMap.put(key, val);
					}													
				}	

			}catch (Exception e){
				e.printStackTrace();
				//wDlg_writeMasterlist.setVisible(false);
				System.out.println("ERROR x1");
			}

			return allMap;				
		}		 
	 
	
	@SuppressWarnings("unchecked")
	private HashMap<String,ArrayList<TCComponentItemRevision>> getValidLatestItemRevisionInAllGroups(HashMap<String,TCComponent[]> groupData,
																									boolean showProgressbar)throws TCException{

		HashMap<String,ArrayList<TCComponentItemRevision>> productRevMap = new HashMap<String,ArrayList<TCComponentItemRevision>>();

		ArrayList<TCComponentItemRevision> productRevList = new ArrayList<TCComponentItemRevision>();

		HashMap<String,String> progressbarData = new HashMap<String,String>();

		//filter out suspended data
		for(String key:groupData.keySet()){
			
			if(isLimiterSet)
				if(limitCounter >= getDataLimit()) break;

			//only unique per group
			progressbarData.put("header", "Getting Latest Released Revision of "+key);
			progressbarData.put("body", "Progress: ");

			productRevList = getGroupFilteredItemLatestRevision(groupData.get(key), showProgressbar, progressbarData);

			//store data in each group and then clear productRevList in each looping
			if(productRevList.size()>0){

				productRevMap.put(key, (ArrayList<TCComponentItemRevision>) productRevList.clone());
				//NproductRevMap.put(key, productRevList.size());								
				productRevList.clear();
			} 
		}	

		return productRevMap;
	}		
	
	
	private  ArrayList<TCComponentItemRevision> getGroupFilteredItemLatestRevision(	TCComponent[] products, 
																					boolean showProgressbar,
																					HashMap<String,String> pbData)throws TCException{
	
			/* NOTE.
			* The following method is to find latest item revision but not suspended				
			*/
			
			WaitingDialog wDlg_loadItemRevision = null;
			if(showProgressbar){
					wDlg_loadItemRevision = new WaitingDialog(app.getDesktop().getFrame(), pbData.get("header"), pbData.get("body"));
					wDlg_loadItemRevision.showDialog();
			}
			
			List<String> productsItemID = new ArrayList<String>();
			ArrayList<TCComponentItemRevision> productrevisions = new ArrayList<TCComponentItemRevision>();
			
			String strOut = "";
			
			int it = 0;
			
			int it_target = products.length; 
			
			for (TCComponent tcComp : products){
			
					//boolean writePrivilege = session.getTCAccessControlService().checkPrivilege(tcComp, "WRITE");
					//if (!writePrivilege) continue;
					
					TCComponentItem item = ((TCComponentItemRevision) tcComp).getItem(); //get product
					
					//update iteration number for progressbar
					it++;
					
					if(item==null) continue;
					
					String itemID = item.getTCProperty("item_id").toString();
					
					//just need one check as the resulted itemRev will also be the same
					if(productsItemID.contains(itemID)) continue;
					
					productsItemID.add(itemID);
					
					TCComponentItemRevision itemRev = TCTools.getLatestReleasedRevision(item); //get latest revision
					
					if (itemRev == null) continue;
					
					if(productrevisions.contains(itemRev)) continue;
									 
					//store to container if it has yet to be recorded
					productrevisions.add(itemRev);
											
					limitCounter++;
					//strOut += "item "+itemRev.toString()+" revision is added\n";						
 
					if(showProgressbar){
						if(isLimiterSet)
							wDlg_loadItemRevision.setProgress(limitCounter, getDataLimit());
						else
							wDlg_loadItemRevision.setProgress(it, it_target);
					}
					
					//out of loop if required data has been satisfied
					if(isLimiterSet)
							if(limitCounter >= getDataLimit()) break;
			
			}								
			
			if(debug){
				if(!strOut.equals(""))
					System.out.println(strOut);
			}		
			
			//close progressbar
			if(showProgressbar)
				wDlg_loadItemRevision.setVisible(false);				
			
			return productrevisions;
	}	

	
	private  ArrayList<TCComponentItemRevision> _getGroupFilteredItemLatestRevision(TCComponent[] products, 
																					boolean showProgressbar,
																					HashMap<String,String> pbData)throws TCException{
		
		/* NOTE.
		 * The following method is to find latest item revision but not suspended				
		 */

		WaitingDialog wDlg_loadItemRevision = null;
		if(showProgressbar){
			wDlg_loadItemRevision = new WaitingDialog(app.getDesktop().getFrame(), pbData.get("header"), pbData.get("body"));
			wDlg_loadItemRevision.showDialog();
		}

		List<String> productIDs = new ArrayList<String>();
		ArrayList<TCComponentItemRevision> productrevisions = new ArrayList<TCComponentItemRevision>();

		String strOut = "";

		int it = 0;
		
		int it_target = products.length; 

		for (TCComponent tcComp : products){
			TCComponentItem item = ((TCComponentItemRevision) tcComp).getItem(); //get product
			
			String itemId = item.getTCProperty("item_id").toString();		
			strOut = "[getGroupItemLatestRevision]itemId: "+itemId;
			
			if(item!=null){
				
				//if product not exist, then add it
				if(!productIDs.contains(itemId)){
					
					TCComponentItemRevision itemRev = TCTools.getLatestReleasedRevision(item); //get latest revision
					if (itemRev != null){
						//store to temporary container
						productrevisions.add(itemRev);
						
						//update list of product
						productIDs.add(itemId);
						
						limitCounter++;
						strOut += ", item revision is added";
						
					}else 
						strOut += ", item revision is NULL";

				}else
					strOut += ", item exists";								
			}	

			if(debug)
				System.out.println(strOut);

			//update iteration number
			it++;

			if(showProgressbar){
				if(isLimiterSet)
					wDlg_loadItemRevision.setProgress(limitCounter, getDataLimit());
				else
					wDlg_loadItemRevision.setProgress(it, it_target);
			}
								
			//out of loop if required data has been satisfied
			if(isLimiterSet)
				if(limitCounter >= getDataLimit()) break;
		
		}								

		//update datalimiter if current iteration still doesn't satisfy the required number
		//if(limitCounter < getDataLimit()){
		//	limitBy = getDataLimit() - limitCounter ;
		//	limitCounter = 0; //reset counter
		//}
				
		//close progressbar
		if(showProgressbar)
			wDlg_loadItemRevision.setVisible(false);				

		return productrevisions;
	}
	
	
	private HashMap<String,TCComponent[]> getAllReleasedItemRevisionInAllGroupsUsingTimeConstraints(String[] groupNames)throws Exception{	
		
		String[] queriesName_product = {"PTGT_Test3"};
		TCComponentQueryType tcQueryType 	= (TCComponentQueryType) session.getTypeComponent("ImanQuery");
		TCComponentQuery tcQuery	= null; 
		
		//get TCComponentQuery
		for(String queryName:queriesName_product){
			tcQuery = (TCComponentQuery) tcQueryType.find(queryName);
			if (tcQuery != null) break;			
		}	
		
		long startTime_function;
		HashMap<String,TCComponent[]> tcComponents_per_group = new HashMap<String,TCComponent[]>();
		
		if(tcQuery == null) {
			return null;
		}
		
		startTime_function = System.nanoTime();
		
		for(int i=0;i<groupNames.length;i++){
				//TCComponent[] tcComps = getTCQueryFindProduct2Result(tcQuery, groupNames[i]);
				
				TCQueryClause[] clauses = tcQuery.describe();
				
				String[] names 	= new String[6];
				String[] values = new String[6];
				
				for (int ii = 0; ii < clauses.length; ii++){
					if (clauses[ii].getAttributeName().equals("owning_group.name")){
						names[0] = clauses[ii].getUserEntryNameDisplay();
						values[0] = groupNames[i];
						
					} else if (clauses[ii].getAttributeName().equals("object_type")){
						names[1] 		= clauses[ii].getUserEntryNameDisplay();
						values[1] 	= clauses[ii].getDefaultValue();
						//objectType = "Product"; //no result
						
					} else if (clauses[ii].getAttributeName().equals("release_status_list.name")){
						names[2] 		= clauses[ii].getUserEntryNameDisplay();
						values[2] 	= clauses[ii].getDefaultValue();
						//statusName = "*";
						
					}else if (clauses[ii].getAttributeName().equals("last_mod_date")){
						names[3] 		= clauses[ii].getUserEntryNameDisplay();
						values[3] 	= "01-May-2022 08:00";
						
					}else if (clauses[ii].getAttributeName().equals("date_released")){
						names[4] 		= clauses[ii].getUserEntryNameDisplay();
						values[4] 	= "01-May-2022 08:00";
						
					}else if (clauses[ii].getAttributeName().equals("creation_date")){
						names[5] 		= clauses[ii].getUserEntryNameDisplay();
						values[5] 	= "01-May-2022 08:00";
					}						
				}

				
				TCComponent[] tcComps = tcQuery.execute(names, values);
		 				
				if (tcComps == null || tcComps.length == 0){
					System.out.println("NO QUERY FOUND FOR GROUP: "+groupNames[i]);
					continue;
				} 	
				
				System.out.println("data member for group: "+groupNames[i]+", is: "+tcComps.length);
				
				//store it
				tcComponents_per_group.put(groupNames[i],tcComps);			
				 
			}		
			
			//if(isDebug()){
			long elapsedTime_function = System.nanoTime() - startTime_function; //in nanosecond		
			System.out.println("--Querying time : "+CommonTools.timeMilliSecondToHMS(elapsedTime_function/1000000)); //input should be in milisecond			
			//}
			
		return tcComponents_per_group;
	}	
	
	
	private HashMap<String,TCComponent[]> getAllReleasedItemRevisionInAllGroups(String[] groupNames)throws Exception{	
		
		String[] queriesName_product 			= {"PTGT_FindProduct2","PTGT_test4"};
		TCComponentQueryType tcQueryType 	= (TCComponentQueryType) session.getTypeComponent("ImanQuery");
		TCComponentQuery tcQuery_product	= null; 
		
		//get TCComponentQuery
		for(String queryName:queriesName_product){
			tcQuery_product = (TCComponentQuery) tcQueryType.find(queryName);
			if (tcQuery_product != null) break;			
		}	
		
		long startTime_function;
		HashMap<String,TCComponent[]> tcComponents_per_group = new HashMap<String,TCComponent[]>();
		
		if (tcQuery_product != null){
			
			startTime_function = System.nanoTime();
			for(int i=0;i<groupNames.length;i++){
				TCComponent[] tcComps = getTCQueryFindProduct2Result(tcQuery_product, groupNames[i]);
				
				if (tcComps == null || tcComps.length == 0){
					System.out.println("NO QUERY FOUND FOR GROUP: "+groupNames[i]);
					continue;
				}					
					
				//store it
				tcComponents_per_group.put(groupNames[i],tcComps);			
				
			}		
			
			//if(isDebug()){
				long elapsedTime_function = System.nanoTime() - startTime_function; //in nanosecond		
				System.out.println("--Querying time : "+CommonTools.timeMilliSecondToHMS(elapsedTime_function/1000000)); //input should be in milisecond			
			//}
			
		}else
			return null;
		
		return tcComponents_per_group;
	}	
	
	
	private TCComponent[] getTCQueryFindProduct2Result(TCComponentQuery tcQuery, String group_names) throws TCException{
		
		TCQueryClause[] clauses = tcQuery.describe();
		
		String[] names 	= new String[3];
		String[] values = new String[3];
		String objectType = "";
		String statusName = "";
		
		for (int i = 0; i < clauses.length; i++){
			if (clauses[i].getAttributeName().equals("owning_group.name")){
				names[0] = clauses[i].getUserEntryNameDisplay();
			} 
			else if (clauses[i].getAttributeName().equals("object_type")){
				names[1] 		= clauses[i].getUserEntryNameDisplay();
				objectType 	= clauses[i].getDefaultValue();
				//objectType = "Product"; //no result
			} 
			else if (clauses[i].getAttributeName().equals("release_status_list.name")){
				names[2] 		= clauses[i].getUserEntryNameDisplay();
				statusName 	= clauses[i].getDefaultValue();
				//statusName = "*";
			}
		}	
		
		values[0] = group_names;
		values[1] = objectType;
		values[2] = statusName;
		
		TCComponent[] tcComps = tcQuery.execute(names, values);
		return tcComps;
	}	
	
	
	private void createReportHeader(){
		
		for( SheetTemplate template: templates ){
			//ArrayList<ArrayList<Object>> headerData = template.getHeaderData();
		  //ArrayList<ArrayList<Object>> headerColors = getHeaderColour();
			
			//text data
			for(ArrayList<Object> hM:template.getHeaderData()){
				int col1 = (Integer)hM.get(1);
				int col2 = (Integer)hM.get(3);
				int row1 = (Integer)hM.get(2);
				int row2 = (Integer)hM.get(4);
				
				String title_value = hM.get(0).toString().trim();	
				
				if(!((col1==col2) && (row1==row2))){
					xlsObj.fillCellRangeWithString(template.getSheetname(), row1, col1, row2, col2, title_value);										
				}else{
					xlsObj.fillCellWithString(template.getSheetname(), row1, col1, title_value);					
				}
				
				//fill in default header colour
				xlsObj.setCellColor(template.getSheetname(), row1, col1, defaultHeaderColour);  
				
			}
			
			//redraw color in case we choose different color than default
			for(ArrayList<Object> hC:template.getHeaderColour()){
				int col1 = (Integer)hC.get(0);
				int row1 = (Integer)hC.get(1);						
				String cellColour = (String)hC.get(2); 
				
				xlsObj.setCellColor(template.getSheetname(), row1, col1, cellColour);
			}
			
			//freeze row
			if(template.getFreezingRow() != null)
				xlsObj.setFreezingRow(template.getSheetname(), template.getFreezingRow());
					
		}
		
	}	
	
	
	private void setColumnsBorder(){
		//only for poi
		
		if(xlsObj.getType().equals("jxl")) {
			//System.out.println("Can not be used for jxl type driver");
			return;
		} 
			
		
		String strout = "";
		for( SheetTemplate template: templates ){
		  strout = "Bordering column for sheet: " + template.getSheetname() + "\n";
		  
			strout += "[row] startIndex: " + (template.startIndex_row+1) + ", endIndex: " + template.getActiveRow() + "\n" ; 
			strout += "[col] startIndex: " + (template.startIndex_col) + ", endIndex: " + template.getDataSize() + "\n" ;
			strout += "done.";
			for(int j=0;j<template.getDataSize();j++){
				xlsObj.setCellRangeBorder(template.getSheetname(), (template.startIndex_row+1), (template.startIndex_col+j), template.getActiveRow(), (template.startIndex_col+j));
		  } 											
			
			System.out.println(strout);
		}			
		
	}
	
	
	private void setAllLayoutsColumnWidth() throws Exception{
		
		for( SheetTemplate template: templates ){				
			for(int j=0;j<template.getDataSize();j++) {			
				
				//if(template.getSheetname().equalsIgnoreCase("Data Hyperlink")){
				//	System.out.println("Setting width of sheet data hyperlink: col: "+(template.startIndex_col+j)+", val: "+template.columnWidth.get(j));
				//}
				
				xlsObj.setColumnWidth(template.getSheetname(), template.startIndex_col+j, template.columnWidth.get(j));
			}			
		}		
		
	}		
	
	
	private boolean isHyperlinkDataRequired() {
		return isHyperlinkDataRequired;
	}
	
	private Integer getDataLimit(){
		return limitBy;
	}	
	
	private boolean isDebug(){
		return debug;
	}
	
	private void setAllColumnWidthAuto() throws Exception{
		
		for( SheetTemplate template: templates ){			
			for(int j=0;j<template.getDataSize();j++) {			
				xlsObj.setColumnWidthAuto(template.getSheetname(), template.startIndex_col+j);
			}			
		}		
		
	}		
	
	
//	private MyPoiExcel createPoiExcel() throws Exception{	
//		
//		if (!directory_output.endsWith("\\"))
//			directory_output = directory_output.concat("\\");		
//				
//		File dirOut = new File(directory_output);
//		if(!dirOut.exists()){
//			//System.out.println("Create directory ... ");
//			dirOut.mkdirs(); //mkdir() will not work
//		}
//		
//		String strout = "Excel output: \n";
//		strout += "- Output directory: " + directory_output + "\n";
//		strout += "- Excel filename: " + filename;
//		System.out.println(strout);
//		
//		//File excelFile 	= new File(xlsDir+xlsFile);				
//		MyPoiExcel xlsObj = new MyPoiExcel(directory_output + filename);	
//															 				
//		return xlsObj;
//	}
//	
//	private MyJxlExcel createExcel() throws Exception{	
//				
//		if (!directory_output.endsWith("\\"))
//			directory_output = directory_output.concat("\\");	
//		
//		File dirOut = new File(directory_output);
//		if(!dirOut.exists()){
//			//System.out.println("Create directory ... ");
//			dirOut.mkdirs(); //mkdir() will not work
//		}		
//		
//		String strout = "Excel output: \n";
//		strout += "Excel temp dir (xlsDir): "+directory_output+"\n";
//		strout += "Excel filename: "+filename+"\n";
//		System.out.println(strout);
//		
//		//File excelFile 	= new File(xlsDir+xlsFile);				
//		MyJxlExcel xlsObj = new MyJxlExcel(directory_output + filename);	
//						
//		xlsObj.setHeaderFormat(	WritableFont.TAHOMA, 11, Alignment.CENTRE, VerticalAlignment.CENTRE, 
//													  Colour.ICE_BLUE, Border.ALL, BorderLineStyle.THIN, Colour.BLACK);
//		
//		//xlsObj.setHeaderMarkerFormat(WritableFont.TAHOMA, 10, Colour.GRAY_50, Alignment.CENTRE, VerticalAlignment.CENTRE);
//						
//		xlsObj.setStringNumberFormat(WritableFont.TAHOMA, 10, Alignment.CENTRE, Border.ALL, BorderLineStyle.THIN, Colour.BLACK);	
//		xlsObj.setIntegerNumberFormat(Alignment.CENTRE, Border.ALL, BorderLineStyle.THIN, Colour.BLACK);								
//		xlsObj.setDoubleNumberFormat(2, Alignment.CENTRE, Border.ALL, BorderLineStyle.THIN, Colour.BLACK);
//									 				
//		return xlsObj;
//	}		
	
}
