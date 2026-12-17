package EmployeeManagementSystem.service;
import EmployeeManagementSystem.entity.RegisterEmployee;
import EmployeeManagementSystem.entity.UserSession;
import EmployeeManagementSystem.repository.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
class FinalHardeningTest {
 @Test void generatedPasswordsMeetPolicyAndDiffer(){
  var service=new EmployeeProfileServiceImpl(mock(SalaryRepository.class),mock(ProjectRepository.class));
  var a=service.generateDefaultPassword(); var b=service.generateDefaultPassword();
  assertTrue(PasswordPolicy.valid(a)); assertTrue(a.length()>=32); assertNotEquals(a,b);
 }
 @Test void secretsExcludedFromDiagnosticStrings(){
  var account=new RegisterEmployee(); account.setPassword("synthetic-password-secret"); account.setOtp("synthetic-otp-secret");
  assertFalse(account.toString().contains("synthetic-password-secret")); assertFalse(account.toString().contains("synthetic-otp-secret"));
  var session=new UserSession(); session.setJwtToken("synthetic-session-secret"); assertFalse(session.toString().contains("synthetic-session-secret"));
 }
}