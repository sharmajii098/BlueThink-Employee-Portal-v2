package EmployeeManagementSystem.deployment;
import EmployeeManagementSystem.EmployeeManagementSystemApplication;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import java.net.URI;
import java.net.http.*;
import static org.junit.jupiter.api.Assertions.*;
/** Real HTTP + full application context on disposable H2, not MySQL certification. */
@SpringBootTest(classes=EmployeeManagementSystemApplication.class,
 webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT, properties={
 "spring.datasource.url=jdbc:h2:mem:portalstartup;MODE=MySQL;NON_KEYWORDS=YEAR,MONTH;DB_CLOSE_DELAY=-1",
 "spring.datasource.driver-class-name=org.h2.Driver", "spring.datasource.username=sa", "spring.datasource.password=",
 "spring.jpa.database-platform=org.hibernate.dialect.H2Dialect", "spring.jpa.hibernate.ddl-auto=create-drop",
 "security.jwt.secret=0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef",
 "hrms.bootstrap-admin.enabled=false", "spring.kafka.listener.auto-startup=false", "spring.kafka.admin.auto-create=false",
 "bluethink.chat.redis-enabled=false", "bluethink.ai.provider=groq"
})
class ApplicationStartupTest {
 @LocalServerPort int port;
 private HttpResponse<String> get(String path) throws Exception {
  return HttpClient.newHttpClient().send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:"+port+path)).GET().build(),HttpResponse.BodyHandlers.ofString());
 }
 @Test void startsAndProtectsPrivateRoutes() throws Exception {
  assertEquals(200,get("/api/health/ready").statusCode());
  assertEquals(401,get("/api/auth/me").statusCode());
  assertEquals(401,get("/api/employees").statusCode());
  assertEquals(401,get("/api/dashboard/stats").statusCode());
 }
 @org.springframework.beans.factory.annotation.Autowired EmployeeManagementSystem.repository.RegisterEmployeeRepository accounts;
 @org.springframework.beans.factory.annotation.Autowired EmployeeManagementSystem.repository.OfficeLocationRepository offices;
 @org.springframework.beans.factory.annotation.Autowired org.springframework.security.crypto.password.PasswordEncoder passwords;
 private HttpResponse<String> send(String path, String method, String token, String body) throws Exception {
  var request=HttpRequest.newBuilder(URI.create("http://127.0.0.1:"+port+path)).timeout(java.time.Duration.ofSeconds(10));
  if(token!=null)request.header("Authorization","Bearer "+token);
  request.header("Content-Type","application/json");
  request.method(method,body==null?HttpRequest.BodyPublishers.noBody():HttpRequest.BodyPublishers.ofString(body));
  return HttpClient.newHttpClient().send(request.build(),HttpResponse.BodyHandlers.ofString());
 }
 @Test void fourRolesCanLoginAndLogoutWithRealJwtAndDatabaseSessions() throws Exception {
  if(offices.findByOfficeName("Main Office").isEmpty()) offices.save(EmployeeManagementSystem.entity.OfficeLocation.builder().officeName("Main Office").latitude(28.61).longitude(77.21).allowedRadius(200.0).build());
  var mapper=new com.fasterxml.jackson.databind.ObjectMapper();
  for(String role:java.util.List.of("ADMIN","HR","MANAGER","EMPLOYEE")) {
   String id="INTEGRATION_"+role;
   var account=new EmployeeManagementSystem.entity.RegisterEmployee();account.setUserId(id);account.setName("Test "+role);account.setRole(role);
   account.setEmail(id.toLowerCase()+"@example.invalid");account.setPassword(passwords.encode("SyntheticPassword123"));accounts.save(account);
   String body="{\"userId\":\""+id+"\",\"password\":\"SyntheticPassword123\",\"latitude\":28.61,\"longitude\":77.21,\"accuracy\":20}";
   var response=send("/api/auth/login","POST",null,body);
   assertEquals(200,response.statusCode(),"Login status for "+role);
   String token=mapper.readTree(response.body()).path("token").asText();assertFalse(token.isBlank());
   assertEquals(200,send("/api/auth/me","GET",token,null).statusCode());
   assertEquals(role.equals("ADMIN")||role.equals("HR")?200:403,send("/api/employees","GET",token,null).statusCode());
   assertEquals(200,send("/api/auth/logout","POST",token,null).statusCode());
   assertEquals(401,send("/api/auth/me","GET",token,null).statusCode());
  }
 }


 private String login(String id,String role) throws Exception {
  var account=new EmployeeManagementSystem.entity.RegisterEmployee();account.setUserId(id);account.setName("Feed "+role);account.setRole(role);
  account.setEmail(id.toLowerCase()+"@example.invalid");account.setPassword(passwords.encode("SyntheticPassword123"));accounts.save(account);
  var response=send("/api/auth/login","POST",null,"{\"userId\":\""+id+"\",\"password\":\"SyntheticPassword123\",\"latitude\":28.61,\"longitude\":77.21,\"accuracy\":20}");
  assertEquals(200,response.statusCode(),"Login status for "+id);
  return new com.fasterxml.jackson.databind.ObjectMapper().readTree(response.body()).path("token").asText();
 }
 @Test void companyFeedPostsLikesCommentsPollsSharesAndModeration() throws Exception {
  if(offices.findByOfficeName("Main Office").isEmpty()) offices.save(EmployeeManagementSystem.entity.OfficeLocation.builder().officeName("Main Office").latitude(28.61).longitude(77.21).allowedRadius(200.0).build());
  var json=new com.fasterxml.jackson.databind.ObjectMapper();
  assertEquals(401,get("/api/feed/posts").statusCode());
  String emp=login("FEED_EMPLOYEE","EMPLOYEE"), hr=login("FEED_HR","HR"), other=login("FEED_OTHER","EMPLOYEE");
  var config=json.readTree(send("/api/feed/config","GET",emp,null).body());
  assertEquals(18874368L,config.path("maxVideoBytes").asLong()); assertEquals(10,config.path("maxImages").asInt());

  var created=send("/api/feed/posts","POST",emp,"{\"body\":\"Hello BlueThink\"}");
  assertEquals(201,created.statusCode(),created.body());
  long postId=json.readTree(created.body()).path("id").asLong();
  assertEquals("TEXT",json.readTree(created.body()).path("kind").asText());
  assertEquals(400,send("/api/feed/posts","POST",emp,"{\"body\":\"   \"}").statusCode());
  assertEquals(400,send("/api/feed/posts","POST",emp,"{\"body\":\"Lunch?\",\"pollOptions\":[\"A\",\"B\"],\"pollDays\":2}").statusCode());
  assertEquals(400,send("/api/feed/posts","POST",emp,"{\"body\":\"Lunch?\",\"pollOptions\":[\"A\",\"a\"],\"pollDays\":3}").statusCode());
  assertEquals(400,send("/api/feed/posts","POST",emp,"{\"body\":\"Photo\",\"mediaIds\":[999999]}").statusCode());
  var poll=json.readTree(send("/api/feed/posts","POST",emp,"{\"body\":\"Lunch where?\",\"pollOptions\":[\"Pantry\",\"Cafe\"],\"pollDays\":3}").body());
  long pollId=poll.path("id").asLong(); long optionId=poll.path("poll").path("options").get(1).path("id").asLong();

  var page=json.readTree(send("/api/feed/posts","GET",hr,null).body());
  assertTrue(page.path("items").size()>=2);
  assertEquals(200,send("/api/feed/posts/"+postId+"/like","POST",hr,null).statusCode());
  assertEquals(200,send("/api/feed/posts/"+postId+"/like","POST",hr,null).statusCode());
  var liked=json.readTree(send("/api/feed/posts/"+postId,"GET",hr,null).body());
  assertEquals(1,liked.path("likeCount").asLong()); assertTrue(liked.path("likedByMe").asBoolean());
  assertEquals(200,send("/api/feed/posts/"+postId+"/like","DELETE",hr,null).statusCode());
  assertEquals(0,json.readTree(send("/api/feed/posts/"+postId,"GET",hr,null).body()).path("likeCount").asLong());

  var comment=send("/api/feed/posts/"+postId+"/comments","POST",hr,"{\"body\":\"Welcome!\"}");
  assertEquals(201,comment.statusCode(),comment.body()); long commentId=json.readTree(comment.body()).path("id").asLong();
  assertEquals(1,json.readTree(send("/api/feed/posts/"+postId+"/comments","GET",emp,null).body()).size());
  assertEquals(403,send("/api/feed/comments/"+commentId,"DELETE",other,null).statusCode());
  assertEquals(200,send("/api/feed/comments/"+commentId,"DELETE",hr,null).statusCode());

  var voted=json.readTree(send("/api/feed/posts/"+pollId+"/vote","POST",other,"{\"optionId\":"+optionId+"}").body());
  assertEquals(1,voted.path("poll").path("totalVotes").asLong()); assertEquals(optionId,voted.path("poll").path("myVoteOptionId").asLong());
  assertEquals(409,send("/api/feed/posts/"+pollId+"/vote","POST",other,"{\"optionId\":"+optionId+"}").statusCode());
  assertEquals(400,send("/api/feed/posts/"+postId+"/vote","POST",other,"{\"optionId\":"+optionId+"}").statusCode());

  var shared=send("/api/feed/posts/"+pollId+"/share","POST",other,"{\"note\":\"Vote please\"}");
  assertEquals(201,shared.statusCode(),shared.body()); long shareId=json.readTree(shared.body()).path("id").asLong();
  assertEquals(pollId,json.readTree(shared.body()).path("shared").path("id").asLong());

  assertEquals(400,send("/api/feed/posts/"+postId+"/report","POST",emp,"{\"reason\":\"my own\"}").statusCode());
  assertEquals(200,send("/api/feed/posts/"+postId+"/report","POST",other,"{\"reason\":\"Not suitable\"}").statusCode());
  assertEquals(403,send("/api/feed/reports","GET",emp,null).statusCode());
  var moderation=json.readTree(send("/api/feed/reports","GET",hr,null).body());
  assertEquals(1,moderation.path("open").size()); assertEquals("Feed EMPLOYEE",moderation.path("open").get(0).path("reporterName").asText());
  assertEquals(403,send("/api/feed/posts/"+postId+"/hide","POST",emp,"{\"reason\":\"no\"}").statusCode());
  assertEquals(200,send("/api/feed/reports/"+moderation.path("open").get(0).path("id").asLong()+"/resolve","POST",hr,"{\"action\":\"HIDE\"}").statusCode());
  var otherView=json.readTree(send("/api/feed/posts","GET",other,null).body()).path("items");
  for(var item:otherView) assertNotEquals(postId,item.path("id").asLong(),"Hidden post must not be in the feed");
  assertEquals(404,send("/api/feed/posts/"+postId,"GET",other,null).statusCode());
  var own=json.readTree(send("/api/feed/posts/"+postId,"GET",emp,null).body());
  assertTrue(own.path("hidden").asBoolean()); assertFalse(own.path("hiddenReason").asText().isBlank());
  assertEquals(1,json.readTree(send("/api/feed/reports","GET",hr,null).body()).path("hidden").size());
  assertEquals(200,send("/api/feed/posts/"+postId+"/unhide","POST",hr,null).statusCode());
  assertEquals(200,send("/api/feed/posts/"+postId,"GET",other,null).statusCode());

  assertEquals(403,send("/api/feed/posts/"+pollId,"DELETE",other,null).statusCode());
  assertEquals(200,send("/api/feed/posts/"+pollId,"DELETE",hr,null).statusCode());
  var afterDelete=json.readTree(send("/api/feed/posts/"+shareId,"GET",other,null).body());
  assertTrue(afterDelete.path("sharedUnavailable").asBoolean());
  assertEquals(404,send("/api/feed/posts/"+pollId,"GET",emp,null).statusCode());
  assertEquals(200,send("/api/feed/highlights","GET",emp,null).statusCode());
  assertEquals(200,send("/api/feed/posts?filter=CELEBRATIONS","GET",emp,null).statusCode());
  assertEquals(400,send("/api/feed/posts?filter=NOPE","GET",emp,null).statusCode());
 }

}
