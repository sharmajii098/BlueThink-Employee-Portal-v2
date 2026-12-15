package EmployeeManagementSystem.messaging.kafka;

import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.Test;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.transaction.UnexpectedRollbackException;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.TransactionTemplate;
import java.util.Arrays;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

class EmployeeCreationOutboxTest {
    @Test void actualCreationMethodDeclaresWriteTransaction() throws Exception {
        var type=Class.forName("EmployeeManagementSystem.service.EmployeeServiceImpl",false,EmployeeCreationOutboxTest.class.getClassLoader());
        var candidates=Arrays.stream(type.getDeclaredMethods()).filter(m->m.getName().equals("saveEmployee")&&m.getParameterCount()==1)
                .filter(m->m.isAnnotationPresent(Transactional.class)).toList();
        assertEquals(1,candidates.size());
        var tx=candidates.get(0).getAnnotation(Transactional.class);
        assertFalse(tx.readOnly());assertTrue(Arrays.asList(tx.rollbackFor()).contains(Exception.class));
    }
    @SuppressWarnings("unchecked")
    @Test void mandatoryEnqueueJoinsCommitAndRollbackEvenWhenCallerCatches() {
        var ds=new JdbcDataSource();ds.setURL("jdbc:h2:mem:"+UUID.randomUUID()+";DB_CLOSE_DELAY=-1");
        var j=new JdbcTemplate(ds);j.execute("CREATE TABLE employee_probe(id BIGINT PRIMARY KEY)");
        j.execute("CREATE TABLE employee_created_outbox(employee_id BIGINT PRIMARY KEY,full_name VARCHAR(255),email VARCHAR(255))");
        var tm=new DataSourceTransactionManager(ds);var tx=new TransactionTemplate(tm);
        var target=new EmployeeCreationOutbox(ds,(KafkaTemplate<String,EmployeeEvent>)mock(KafkaTemplate.class),tm);
        var advice=new TransactionInterceptor();advice.setTransactionManager(tm);advice.setTransactionAttributeSource(new AnnotationTransactionAttributeSource());
        var factory=new ProxyFactory(target);factory.setProxyTargetClass(true);factory.addAdvice(advice);
        var o=(EmployeeCreationOutbox)factory.getProxy();
        assertThrows(IllegalTransactionStateException.class,()->o.enqueue(new EmployeeEvent(1L,"Synthetic","test@example.invalid")));
        tx.executeWithoutResult(s->{j.update("INSERT INTO employee_probe VALUES(1)");o.enqueue(new EmployeeEvent(1L,"Synthetic","test@example.invalid"));s.setRollbackOnly();});
        assertEquals(0L,j.queryForObject("SELECT COUNT(*) FROM employee_probe",Long.class).longValue());
        assertEquals(0L,j.queryForObject("SELECT COUNT(*) FROM employee_created_outbox",Long.class).longValue());
        tx.executeWithoutResult(s->{j.update("INSERT INTO employee_probe VALUES(2)");o.enqueue(new EmployeeEvent(2L,"Synthetic","test@example.invalid"));});
        assertEquals(1L,j.queryForObject("SELECT COUNT(*) FROM employee_created_outbox",Long.class).longValue());
        assertThrows(UnexpectedRollbackException.class,()->tx.executeWithoutResult(s->{j.update("INSERT INTO employee_probe VALUES(3)");try{o.enqueue(new EmployeeEvent(2L,"Synthetic","test@example.invalid"));}catch(RuntimeException expected){}}));
        assertEquals(0L,j.queryForObject("SELECT COUNT(*) FROM employee_probe WHERE id=3",Long.class).longValue());
    }
}
