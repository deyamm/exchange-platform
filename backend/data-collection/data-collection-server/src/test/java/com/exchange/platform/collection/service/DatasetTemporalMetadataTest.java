package com.exchange.platform.collection.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.exchange.platform.collection.api.enums.CommonStatus;
import com.exchange.platform.collection.api.enums.DatasetStatus;
import com.exchange.platform.collection.api.request.execution.DatasetMetadataUpdateRequest;
import com.exchange.platform.collection.api.request.execution.MetricDatasetQueryRequest;
import com.exchange.platform.collection.entity.dataType.DataTypeVersion;
import com.exchange.platform.collection.entity.datasource.DataSourceConfig;
import com.exchange.platform.collection.entity.execution.Dataset;
import com.exchange.platform.collection.entity.execution.DatasetMetadata;
import com.exchange.platform.collection.entity.tasks.StorageColumnMapping;
import com.exchange.platform.collection.entity.tasks.StorageMapping;
import com.exchange.platform.collection.mapper.dataType.DataTypeVersioinMapper;
import com.exchange.platform.collection.mapper.datasource.DataSourceConfigMapper;
import com.exchange.platform.collection.mapper.execution.DatasetMapper;
import com.exchange.platform.collection.mapper.execution.DatasetMetadataMapper;
import com.exchange.platform.collection.mapper.tasks.StorageColumnMappingMapper;
import com.exchange.platform.collection.mapper.tasks.StorageMappingMapper;
import com.exchange.platform.collection.service.impl.DatasetServiceImpl;
import com.exchange.platform.common.core.exception.BusinessException;
import com.exchange.platform.collection.api.response.execution.MetricDatasetExecutionView;

/** 通过真实服务保存和读取元数据，验证财务配置和执行绑定一致。 */
class DatasetTemporalMetadataTest {
    private final DatasetMapper datasets = mock(DatasetMapper.class);
    private final DatasetMetadataMapper metadata = mock(DatasetMetadataMapper.class);
    private final DataTypeVersioinMapper versions = mock(DataTypeVersioinMapper.class);
    private final StorageMappingMapper mappings = mock(StorageMappingMapper.class);
    private final StorageColumnMappingMapper columns = mock(StorageColumnMappingMapper.class);
    private final DataSourceConfigMapper sources = mock(DataSourceConfigMapper.class);
    private final List<DatasetMetadata> stored = new ArrayList<>();
    private final DatasetServiceImpl service = new DatasetServiceImpl(datasets, metadata, null, null, versions,
            columns, mappings, sources, null);

    /** 数据库组件使用内存桩；时间事实仍由服务从保存结果解析。 */
    @BeforeEach
    void prepare() {
        Dataset dataset = new Dataset().setId(1L).setDatasetCode("D").setAssetType("STOCK")
                .setDatasetStatus(DatasetStatus.ENABLED).setDataTypeCode("F").setDataTypeVersionNo(1)
                .setStorageMappingCode("MAP");
        when(datasets.selectOne(any())).thenReturn(dataset);
        when(datasets.selectList(any())).thenReturn(List.of(dataset));
        when(metadata.selectList(any())).thenAnswer(call -> List.copyOf(stored));
        when(metadata.insert(any())).thenAnswer(call -> {
            stored.add(call.getArgument(0));
            return 1;
        });
        DataTypeVersion version = new DataTypeVersion().setDataTypeCode("F").setVersion(1).setFieldSchemaContent("""
                [{"fieldCode":"report","fieldType":"DATE"},{"fieldCode":"ann","fieldType":"DATETIME"},
                 {"fieldCode":"revision","fieldType":"INTEGER"},{"fieldCode":"value","fieldType":"DECIMAL"},
                 {"fieldCode":"full_symbol","fieldType":"STRING"}]
                """);
        when(versions.selectOne(any())).thenReturn(version);
        when(versions.selectList(any())).thenReturn(List.of(version));
        when(mappings.selectList(any())).thenReturn(List.of(new StorageMapping().setStorageMappingCode("MAP")
                .setDataSourceCode("SOURCE").setPhysicalSchemaName("type_finance_data").setPhysicalTableName("reports")));
        when(sources.selectList(any())).thenReturn(List.of(new DataSourceConfig().setDataSourceCode("SOURCE")
                .setDataSourceType("MYSQL").setStatus(CommonStatus.ENABLED)));
        when(columns.selectList(any())).thenReturn(List.of("report", "ann", "revision", "value", "full_symbol").stream()
                .map(code -> new StorageColumnMapping().setStorageMappingCode("MAP").setDataTypeFieldCode(code)
                        .setPhysicalColumnName("p_" + code)).toList());
    }

    /** 请求项顺序不影响分类校验，保存结果直接用于当前版本执行绑定。 */
    @Test
    void structuredFinancialMetadataRoundTripsToExecutionBinding() {
        save(List.of(item("financial_available_time_field", "ann"), item("financial_revision_field", "revision"),
                item("data_time_field", "report"), item("data_granularity", "{\"unit\":\"QUARTER\",\"interval\":1}"),
                item("dataset_category", "FINANCIAL")));
        MetricDatasetExecutionView binding = service.getDatasetsForMetricExecution(new MetricDatasetQueryRequest(List.of("D"))).get(0);
        assertEquals("FINANCIAL", binding.getTemporalMetadata().getCategory());
        assertEquals("ann", binding.getTemporalMetadata().getAvailableTimeField());
        assertEquals("QUARTER", binding.getTemporalMetadata().getUnit());
        assertEquals("DECIMAL", binding.getFieldTypes().get("value"));
        assertEquals("p_report", binding.getDataTimeColumn());
        assertEquals("p_ann", binding.getFields().get("ann"));
    }

    /** API 也拒绝普通数据集的财务字段、重复键和小数间隔。 */
    @Test
    void invalidMetadataCannotBeSaved() {
        assertThrows(BusinessException.class, () -> save(List.of(item("financial_available_time_field", "ann"))));
        assertThrows(BusinessException.class, () -> save(List.of(item("dataset_category", "FINANCIAL"))));
        assertThrows(BusinessException.class, () -> save(List.of(item("dataset_category", "GENERAL"), item("dataset_category", "GENERAL"))));
        assertThrows(BusinessException.class,
                () -> save(List.of(item("data_granularity", "{\"unit\":\"DAY\",\"interval\":1.5}"))));
        assertThrows(BusinessException.class, () -> save(List.of(item("data_time_field", "value"))));
    }

    /** 切回普通类别时删除两项已保存的财务元数据。 */
    @Test
    void switchingToGeneralDeletesFinancialMetadata() {
        stored.add(new DatasetMetadata().setDatasetId(1L).setMetadataGroup("BUSINESS")
                .setMetadataKey("dataset_category").setMetadataValue("FINANCIAL"));
        save(List.of(item("dataset_category", "GENERAL")));
        verify(metadata, times(2)).delete(any());
    }

    /** 复用现有 items 接口，不引入另一套保存协议。 */
    private void save(List<DatasetMetadataUpdateRequest.Item> items) {
        service.updateMetadata("D", new DatasetMetadataUpdateRequest(null, null, items));
    }

    /** 构建结构化控件对应的一项元数据。 */
    private DatasetMetadataUpdateRequest.Item item(String key, String value) {
        return new DatasetMetadataUpdateRequest.Item("BUSINESS", key, null, value, null, null);
    }
}
