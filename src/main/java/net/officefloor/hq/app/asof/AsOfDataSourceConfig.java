package net.officefloor.hq.app.asof;

import java.sql.Connection;
import java.sql.SQLException;
import javax.sql.DataSource;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.datasource.DelegatingDataSource;

/**
 * Routes the app's connections: a request reading the sheet as of a date (see {@link AsOfFilter})
 * reads its scratch database, every other one the store. The services and repositories are the
 * same either way, so every figure on the screen is worked out by the same code as of the date.
 */
@Configuration(proxyBeanMethods = false)
public class AsOfDataSourceConfig {

    static final class AsOfDataSource extends DelegatingDataSource {
        AsOfDataSource(DataSource store) {
            super(store);
        }

        @Override
        public Connection getConnection() throws SQLException {
            DataSource scratch = AsOfContext.current();
            return scratch != null ? scratch.getConnection() : super.getConnection();
        }

        @Override
        public Connection getConnection(String username, String password) throws SQLException {
            DataSource scratch = AsOfContext.current();
            return scratch != null ? scratch.getConnection() : super.getConnection(username, password);
        }
    }

    @Bean
    static BeanPostProcessor asOfDataSourceRouting() {
        return new BeanPostProcessor() {
            @Override
            public Object postProcessAfterInitialization(Object bean, String beanName) {
                if (bean instanceof DataSource ds && "dataSource".equals(beanName) && !(bean instanceof AsOfDataSource)) {
                    return new AsOfDataSource(ds);
                }
                return bean;
            }
        };
    }
}
