package com.kellen.mcp.config;

import com.alibaba.druid.pool.DruidDataSource;
import com.baomidou.dynamic.datasource.creator.DataSourceProperty;
import com.baomidou.dynamic.datasource.creator.druid.DruidDataSourceCreator;
import com.baomidou.dynamic.datasource.spring.boot.autoconfigure.DynamicDataSourceProperties;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.ConfigurationPropertySources;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * application.yml 的连接池设置按 dynamic-datasource 建池的同一流程生效：全局 druid 块合并进各池，
 * 再由 Druid 读入。池设成懒加载，不连数据库，只读各池实际生效的值。
 */
class DataSourcePoolSettingsTest {

    /**
     * 借连接最多等 1000 毫秒（服务间熔断限流设计稿）：比调用方等这次调用的时间短（Dubbo 3 秒、网关 9 秒），
     * 连接池被占满时本服务先放弃，不替已经走掉的调用方占着线程。必须是正数，Druid 的 -1 表示一直等。
     */
    @Test
    void everyPoolStopsWaitingForAConnectionWithinOneSecond() throws IOException {
        DynamicDataSourceProperties properties = bindApplicationYaml();
        assertThat(properties.getDatasource()).containsKeys("master", "gray");
        DruidDataSourceCreator creator = new DruidDataSourceCreator(properties.getDruid(), null);
        for (Map.Entry<String, DataSourceProperty> pool : properties.getDatasource().entrySet()) {
            DataSourceProperty property = pool.getValue();
            property.setPoolName(pool.getKey());
            property.setLazy(true);
            try (DruidDataSource druid = (DruidDataSource) creator.createDataSource(property)) {
                assertThat(druid.getMaxWait()).as(pool.getKey()).isPositive().isLessThanOrEqualTo(1000L);
            }
        }
    }

    /** 用 Spring Boot 绑定配置属性的同一个绑定器读 application.yml，键名写错就绑不上。 */
    private static DynamicDataSourceProperties bindApplicationYaml() throws IOException {
        var sources = new YamlPropertySourceLoader().load("application.yml", new ClassPathResource("application.yml"));
        return new Binder(ConfigurationPropertySources.from(sources))
                .bind(DynamicDataSourceProperties.PREFIX, DynamicDataSourceProperties.class)
                .get();
    }
}
