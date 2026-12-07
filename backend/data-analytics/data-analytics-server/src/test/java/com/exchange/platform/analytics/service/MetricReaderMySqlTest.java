package com.exchange.platform.analytics.service;

import static org.junit.jupiter.api.Assertions.*;
import java.nio.file.*;
import java.util.*;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.JsonNode;
import java.io.OutputStream;

/** Executes SQL emitted by the actual Python reader against an isolated MySQL. */
@EnabledIfSystemProperty(named="analytics.alert.mysql.integration",matches="true")
class MetricReaderMySqlTest {
    @Test void visibilityBeforePeriodLimitAndIndependentTargetBounds() throws Exception {
        try(AlertRuleMySqlFixture db=new AlertRuleMySqlFixture()) {
            db.jdbc.execute("CREATE DATABASE type_exchange_data");
            db.jdbc.execute("CREATE TABLE type_exchange_data.temporal_fixture (symbol VARCHAR(30),report_date DATE,announcement DATETIME,revision INT,value DECIMAL(30,18))");
            for(String target:List.of("A","B")) for(int year=2020;year<=2025;year++)
                db.jdbc.update("INSERT INTO type_exchange_data.temporal_fixture VALUES (?, ?, ?, 1, ?)",target,year+"-12-31",(year+1)+"-03-01",year);
            db.jdbc.update("INSERT INTO type_exchange_data.temporal_fixture VALUES ('A','2025-12-31','2027-01-01',2,999)");
            Map<String, Object> input=Map.of("schemaName","type_exchange_data","tableName","temporal_fixture","datasetCode","fixture","dataSourceCode","exchange","storageType","MYSQL",
                "targetCodeColumn","symbol","dataTimeColumn","report_date","temporal",Map.of("periodColumn","report_date","availableTimeColumn","announcement","versionColumn","revision","sourceUnit","YEAR","sourceInterval",1,"financial",true,"availableDateOnly",false,"dailyClose",false),
                "metrics",List.of(Map.of("metricCode","M","physicalColumn","value","outputUnit","NUMBER","capabilities",Map.of("dataType","NUMBER","semanticType","NUMBER","methods",List.of("NONE"),"geometricModes",List.of("VALUE"),"periods",List.of(),"outputUnit","NUMBER"))));
            Path root=Path.of("").toAbsolutePath();while(!Files.isDirectory(root.resolve("data-server")))root=root.getParent();
            String script="import json,sys\nfrom datetime import datetime\nfrom app.schemas.analytics.metric_analysis import AnalysisBinding\nfrom app.service.analytics.metric_analysis_service import history_sql\nb=AnalysisBinding(**json.load(sys.stdin))\ns,p=history_sql(b,['A','B'],datetime(2026,12,3,18),2)\nprint(json.dumps({'sql':s}))\n";
            ProcessBuilder builder=new ProcessBuilder(System.getProperty("analytics.python","python3"),"-c",script).directory(root.resolve("data-server").toFile()).redirectError(ProcessBuilder.Redirect.INHERIT);
            Process python=builder.start();ObjectMapper json=new ObjectMapper();try(OutputStream out=python.getOutputStream()){json.writeValue(out,input);}
            JsonNode query=json.readTree(python.getInputStream());assertEquals(0,python.waitFor());
            HashMap<String, Object> params=new HashMap<String,Object>();params.put("target_0","A");params.put("target_1","B");params.put("as_of",LocalDateTime.of(2026,12,3,18,0));params.put("max_rows",3);params.put("input_cap",100001);
            List<Map<String, Object>> rows=new NamedParameterJdbcTemplate(db.dataSource).queryForList(query.get("sql").asText(),params);
            assertEquals(6,rows.size());
            assertEquals(3,rows.stream().filter(row->row.get("target_code").equals("B")).count());
            assertTrue(rows.stream().noneMatch(row->row.get("source_version").toString().equals("2")),"future revision must be removed before period truncation");
            assertTrue(rows.stream().allMatch(row->Integer.parseInt(row.get("input_rank").toString())<=3));
        }
    }
}
