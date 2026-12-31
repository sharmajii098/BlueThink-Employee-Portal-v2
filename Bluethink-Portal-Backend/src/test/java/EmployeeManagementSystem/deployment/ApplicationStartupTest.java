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
 "bluethink.chat.redis-enabled=false", "bluethink.ai.provider=groq", "chat.antivirus.required=false"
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
 @Test void aiChatStreamsAnswersAndAnswersCanBeRated() throws Exception {
  if(offices.findByOfficeName("Main Office").isEmpty()) offices.save(EmployeeManagementSystem.entity.OfficeLocation.builder().officeName("Main Office").latitude(28.61).longitude(77.21).allowedRadius(200.0).build());
  var json=new com.fasterxml.jackson.databind.ObjectMapper();
  assertEquals(401,send("/api/ai/chat/stream","POST",null,"{\"message\":\"hello\"}").statusCode());
  assertEquals(401,send("/api/ai/attachments","POST",null,"{}").statusCode());
  assertEquals(401,send("/api/ai/transcribe","POST",null,"{}").statusCode());
  String emp=login("AI_EMPLOYEE","EMPLOYEE"), hr=login("AI_HR","HR");
  var streamed=send("/api/ai/chat/stream","POST",emp,"{\"message\":\"What is my leave balance?\"}");
  assertEquals(200,streamed.statusCode(),streamed.body());
  assertTrue(streamed.headers().firstValue("Content-Type").orElse("").startsWith("text/event-stream"));
  String body=streamed.body();
  assertTrue(body.contains("event: status"),body);
  assertTrue(body.contains("event: done")||body.contains("event: error"),body);
  var invalid=send("/api/ai/chat/stream","POST",emp,"{\"message\":\"\"}");
  assertTrue(invalid.body().contains("event: error"),invalid.body());
  assertTrue(invalid.body().contains("\"status\":400"),invalid.body());
  var expiredFile=send("/api/ai/chat/stream","POST",emp,"{\"message\":\"What does this say?\",\"attachmentIds\":[\"missing\"]}");
  assertTrue(expiredFile.body().contains("event: error")&&expiredFile.body().contains("attach it again"),expiredFile.body());
  if(body.contains("event: done")){
   String done=body.substring(body.indexOf("event: done"));
   long entryId=json.readTree(done.substring(done.indexOf("data: ")+6,done.indexOf("\n",done.indexOf("data: ")))).path("entryId").asLong();
   assertTrue(entryId>0,done);
   assertEquals(200,send("/api/ai/feedback","POST",emp,"{\"entryId\":"+entryId+",\"rating\":-1,\"comment\":\"Missing my sick leave\"}").statusCode());
   assertEquals(200,send("/api/ai/feedback","POST",emp,"{\"entryId\":"+entryId+",\"rating\":-1}").statusCode());
   assertTrue(send("/api/ai/feedback","POST",hr,"{\"entryId\":"+entryId+",\"rating\":1}").statusCode()>=400,"Only the person who asked may rate an answer");
   var summary=json.readTree(send("/api/ai/feedback/summary","GET",hr,null).body());
   assertEquals(1,summary.path("notHelpful").asLong());
   assertTrue(summary.path("recentNotHelpful").path(0).path("question").asText().toLowerCase().contains("leave"),summary.toString());
  }
  assertTrue(send("/api/ai/feedback","POST",emp,"{\"entryId\":1,\"rating\":5}").statusCode()>=400);
  assertEquals(403,send("/api/ai/feedback/summary","GET",emp,null).statusCode());
  assertEquals(200,send("/api/ai/feedback/summary","GET",hr,null).statusCode());
 }
 @org.springframework.beans.factory.annotation.Autowired EmployeeManagementSystem.repository.EmployeeRepository employeeRows;
 @org.springframework.beans.factory.annotation.Autowired EmployeeManagementSystem.repository.AttendanceRepository attendanceRows;
 @Test void hrInsightsShowPatternsWithTheirReasonsAndOnlyToHrAdminAndManagers() throws Exception {
  if(offices.findByOfficeName("Main Office").isEmpty()) offices.save(EmployeeManagementSystem.entity.OfficeLocation.builder().officeName("Main Office").latitude(28.61).longitude(77.21).allowedRadius(200.0).build());
  var json=new com.fasterxml.jackson.databind.ObjectMapper();
  String hr=login("INS_HR","HR"), emp=login("INS_EMP","EMPLOYEE");
  var person=new EmployeeManagementSystem.entity.Employee();
  person.setFullName("Late Larry");person.setEmail("late.larry@example.invalid");person.setDateOfBirth(java.time.LocalDate.of(1995,5,5));
  person.setRegisterEmployee(accounts.findByUserId("INS_EMP"));
  person=employeeRows.save(person);
  var today=java.time.LocalDate.now(java.time.ZoneId.of("Asia/Kolkata"));
  for(int i=1;i<=4;i++){
   var a=new EmployeeManagementSystem.entity.Attendance();a.setEmployee(person);a.setDate(today.minusDays(i));a.setAttendanceDate(today.minusDays(i));
   a.setStatus(EmployeeManagementSystem.enums.AttendanceStatus.LATE);a.setWorkingHours(8.0);attendanceRows.save(a);
  }
  assertEquals(403,send("/api/ai/insights","GET",emp,null).statusCode());
  assertEquals(401,send("/api/ai/insights","GET",null,null).statusCode());
  var report=send("/api/ai/insights?days=30","GET",hr,null);
  assertEquals(200,report.statusCode(),report.body());
  var body=json.readTree(report.body());
  assertEquals("COMPANY",body.path("scope").asText());
  boolean found=false;
  for(var a:body.path("alerts")) if("INS_EMP".equals(a.path("userId").asText())&&"LATE_PATTERN".equals(a.path("kind").asText())){found=true;assertTrue(a.path("reasons").get(0).asText().startsWith("Late 4 times"),a.toString());}
  assertTrue(found,report.body());
  var todayView=send("/api/ai/insights/today","GET",hr,null);
  assertEquals(200,todayView.statusCode(),todayView.body());
  assertTrue(json.readTree(todayView.body()).path("people").asInt()>=1);
 }
 @org.springframework.beans.factory.annotation.Autowired EmployeeManagementSystem.repository.EmployeeProfileRepository payrollProfiles;
 @Test void payrollGenerationSkipsEmployeesWhoAreNotReadyAndSaysWhy() throws Exception {
  if(offices.findByOfficeName("Main Office").isEmpty()) offices.save(EmployeeManagementSystem.entity.OfficeLocation.builder().officeName("Main Office").latitude(28.61).longitude(77.21).allowedRadius(200.0).build());
  var json=new com.fasterxml.jackson.databind.ObjectMapper();
  String hr=login("PAY_HR","HR"), emp=login("PAY_EMP","EMPLOYEE");
  var profile=new EmployeeManagementSystem.entity.EmployeeProfile();
  profile.setUserId("PAY_NOSTRUCT");profile.setFullName("No Structure Nina");profile.setEmail("no.structure@example.invalid");
  profile.setDob(java.time.LocalDate.of(1994,4,4));profile.setStatus("ACTIVE");
  payrollProfiles.save(profile);
  assertEquals(403,send("/api/salaries/generate","POST",emp,"{\"month\":\"September\",\"year\":2026}").statusCode());
  var run=send("/api/salaries/generate","POST",hr,"{\"month\":\"September\",\"year\":2026}");
  assertEquals(200,run.statusCode(),run.body());
  var body=json.readTree(run.body());
  boolean reported=false;
  for(var e:body.path("errors")) if("PAY_NOSTRUCT".equals(e.path("userId").asText())){reported=true;assertEquals("No salary structure",e.path("reason").asText(),e.toString());}
  assertTrue(reported,run.body());
  for(var r:body.path("records")) assertNotEquals("PAY_NOSTRUCT",r.path("employeeCode").asText());
  assertTrue(body.path("skipped").asInt()>=1,run.body());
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

 private HttpResponse<String> upload(String token, byte[] bytes, String filename, String type) throws Exception {
  String boundary="----bt"+System.nanoTime();
  var out=new java.io.ByteArrayOutputStream();
  out.write(("--"+boundary+"\r\nContent-Disposition: form-data; name=\"file\"; filename=\""+filename+"\"\r\nContent-Type: "+type+"\r\n\r\n").getBytes(java.nio.charset.StandardCharsets.UTF_8));
  out.write(bytes); out.write(("\r\n--"+boundary+"--\r\n").getBytes(java.nio.charset.StandardCharsets.UTF_8));
  var request=HttpRequest.newBuilder(URI.create("http://127.0.0.1:"+port+"/api/feed/media")).timeout(java.time.Duration.ofSeconds(20))
    .header("Authorization","Bearer "+token).header("Content-Type","multipart/form-data; boundary="+boundary)
    .POST(HttpRequest.BodyPublishers.ofByteArray(out.toByteArray())).build();
  return HttpClient.newHttpClient().send(request,HttpResponse.BodyHandlers.ofString());
 }
 private static byte[] tinyPng() {
  return java.util.Base64.getDecoder().decode("iVBORw0KGgoAAAANSUhEUgAAAAIAAAACCAIAAAD91JpzAAAAEUlEQVR4nGP4z8DwnwEEQAwAG/ID/U0/Ov8AAAAASUVORK5CYII=");
 }
 @Test void companyFeedInstagramFeatures() throws Exception {
  if(offices.findByOfficeName("Main Office").isEmpty()) offices.save(EmployeeManagementSystem.entity.OfficeLocation.builder().officeName("Main Office").latitude(28.61).longitude(77.21).allowedRadius(200.0).build());
  var json=new com.fasterxml.jackson.databind.ObjectMapper();
  String a=login("IG_A","EMPLOYEE"), b=login("IG_B","EMPLOYEE"), hr=login("IG_HR","HR");

  // @mentions and #hashtags
  var post=json.readTree(send("/api/feed/posts","POST",a,"{\"body\":\"Team lunch #TeamLunch with @IG_B and @NOBODY_HERE\"}").body());
  long postId=post.path("id").asLong();
  assertEquals("Feed EMPLOYEE",post.path("mentions").path("IG_B").asText());
  assertTrue(post.path("mentions").path("NOBODY_HERE").isMissingNode());
  var tagged=json.readTree(send("/api/feed/posts?tag=teamlunch","GET",b,null).body()).path("items");
  assertEquals(1,tagged.size()); assertEquals(postId,tagged.get(0).path("id").asLong());
  assertEquals(0,json.readTree(send("/api/feed/posts?tag=nothinghere","GET",b,null).body()).path("items").size());
  assertEquals(400,send("/api/feed/posts?tag=a","GET",b,null).statusCode());
  boolean popular=false; for(var t:json.readTree(send("/api/feed/tags","GET",b,null).body())) popular|="teamlunch".equals(t.path("tag").asText());
  assertTrue(popular,"teamlunch should be a popular tag");

  // emoji reactions: one per person, can be changed
  assertEquals(200,send("/api/feed/posts/"+postId+"/like","POST",b,"{\"reaction\":\"CLAP\"}").statusCode());
  var reacted=json.readTree(send("/api/feed/posts/"+postId,"GET",b,null).body());
  assertEquals("CLAP",reacted.path("myReaction").asText()); assertEquals(1,reacted.path("likeCount").asLong());
  assertEquals("CLAP",reacted.path("topReactions").get(0).asText());
  assertEquals(200,send("/api/feed/posts/"+postId+"/like","POST",b,"{\"reaction\":\"LIKE\"}").statusCode());
  reacted=json.readTree(send("/api/feed/posts/"+postId,"GET",b,null).body());
  assertEquals("LIKE",reacted.path("myReaction").asText()); assertEquals(1,reacted.path("likeCount").asLong());
  assertEquals(400,send("/api/feed/posts/"+postId+"/like","POST",b,"{\"reaction\":\"ANGRY\"}").statusCode());

  // saved posts are private to the person who saved them
  assertEquals(200,send("/api/feed/posts/"+postId+"/save","POST",b,null).statusCode());
  assertEquals(200,send("/api/feed/posts/"+postId+"/save","POST",b,null).statusCode());
  assertTrue(json.readTree(send("/api/feed/posts/"+postId,"GET",b,null).body()).path("savedByMe").asBoolean());
  assertEquals(1,json.readTree(send("/api/feed/posts?filter=SAVED","GET",b,null).body()).path("items").size());
  assertEquals(0,json.readTree(send("/api/feed/posts?filter=SAVED","GET",a,null).body()).path("items").size());
  assertEquals(200,send("/api/feed/posts/"+postId+"/save","DELETE",b,null).statusCode());
  assertEquals(0,json.readTree(send("/api/feed/posts?filter=SAVED","GET",b,null).body()).path("items").size());

  // replies and comment likes
  long top=json.readTree(send("/api/feed/posts/"+postId+"/comments","POST",b,"{\"body\":\"Count me in\"}").body()).path("id").asLong();
  var reply=json.readTree(send("/api/feed/posts/"+postId+"/comments","POST",a,"{\"body\":\"Great @IG_B\",\"parentId\":"+top+"}").body());
  assertEquals(top,reply.path("parentId").asLong()); assertEquals("Feed EMPLOYEE",reply.path("mentions").path("IG_B").asText());
  var deep=json.readTree(send("/api/feed/posts/"+postId+"/comments","POST",b,"{\"body\":\"Thanks\",\"parentId\":"+reply.path("id").asLong()+"}").body());
  assertEquals(top,deep.path("parentId").asLong(),"A reply to a reply goes under the first comment");
  assertEquals(400,send("/api/feed/posts/"+postId+"/comments","POST",b,"{\"body\":\"x\",\"parentId\":99999999}").statusCode());
  assertEquals(200,send("/api/feed/comments/"+top+"/like","POST",a,null).statusCode());
  var thread=json.readTree(send("/api/feed/posts/"+postId+"/comments","GET",a,null).body());
  assertEquals(3,thread.size());
  assertEquals(2,thread.get(0).path("replyCount").asLong()); assertEquals(1,thread.get(0).path("likeCount").asLong()); assertTrue(thread.get(0).path("likedByMe").asBoolean());
  assertEquals(200,send("/api/feed/comments/"+top+"/like","DELETE",a,null).statusCode());
  assertEquals(1,json.readTree(send("/api/feed/posts/"+postId,"GET",a,null).body()).path("comments").size(),"Only first-level comments are previewed");
  assertEquals(200,send("/api/feed/comments/"+top,"DELETE",b,null).statusCode());
  assertEquals(0,json.readTree(send("/api/feed/posts/"+postId+"/comments","GET",a,null).body()).size(),"Replies go with their comment");

  // people: profile grid and @mention suggestions
  var profile=json.readTree(send("/api/feed/people/IG_A","GET",b,null).body());
  assertEquals(1,profile.path("posts").asLong()); assertEquals(1,profile.path("likesReceived").asLong()); assertFalse(profile.path("me").asBoolean());
  assertTrue(json.readTree(send("/api/feed/people/IG_A","GET",a,null).body()).path("me").asBoolean());
  assertEquals(404,send("/api/feed/people/NOBODY_HERE","GET",a,null).statusCode());
  assertEquals(1,json.readTree(send("/api/feed/posts?author=IG_A","GET",b,null).body()).path("items").size());
  assertTrue(json.readTree(send("/api/feed/people?q=ig_","GET",a,null).body()).size()>=3);
  assertEquals(0,json.readTree(send("/api/feed/people?q=","GET",a,null).body()).size());

  // stories: everyone sees them for 24 hours, only the author sees who viewed
  var uploaded=upload(a,tinyPng(),"story.png","image/png");
  assertEquals(201,uploaded.statusCode(),uploaded.body());
  long mediaId=json.readTree(uploaded.body()).path("id").asLong();
  assertEquals(404,send("/api/feed/media/"+mediaId,"GET",b,null).statusCode(),"Not visible before it is shared");
  var story=send("/api/feed/stories","POST",a,"{\"mediaId\":"+mediaId+",\"caption\":\"Morning!\"}");
  assertEquals(201,story.statusCode(),story.body()); long storyId=json.readTree(story.body()).path("id").asLong();
  assertEquals(400,send("/api/feed/stories","POST",a,"{\"mediaId\":"+mediaId+"}").statusCode());
  assertEquals(400,send("/api/feed/stories","POST",b,"{\"mediaId\":"+mediaId+"}").statusCode());
  var groups=json.readTree(send("/api/feed/stories","GET",b,null).body());
  assertEquals(1,groups.size()); assertEquals("IG_A",groups.get(0).path("author").path("username").asText());
  assertFalse(groups.get(0).path("allSeen").asBoolean()); assertTrue(groups.get(0).path("stories").get(0).path("viewCount").isNull());
  assertEquals(200,send("/api/feed/media/"+mediaId,"GET",b,null).statusCode());
  assertEquals(200,send("/api/feed/stories/"+storyId+"/view","POST",b,null).statusCode());
  assertEquals(200,send("/api/feed/stories/"+storyId+"/view","POST",b,null).statusCode());
  assertTrue(json.readTree(send("/api/feed/stories","GET",b,null).body()).get(0).path("allSeen").asBoolean());
  var viewers=json.readTree(send("/api/feed/stories/"+storyId+"/viewers","GET",a,null).body());
  assertEquals(1,viewers.size()); assertEquals("IG_B",viewers.get(0).path("person").path("username").asText());
  assertEquals(1,json.readTree(send("/api/feed/stories","GET",a,null).body()).get(0).path("stories").get(0).path("viewCount").asLong());
  assertEquals(403,send("/api/feed/stories/"+storyId+"/viewers","GET",b,null).statusCode());
  assertEquals(403,send("/api/feed/stories/"+storyId,"DELETE",b,null).statusCode());
  assertEquals(200,send("/api/feed/stories/"+storyId,"DELETE",hr,null).statusCode());
  assertEquals(0,json.readTree(send("/api/feed/stories","GET",b,null).body()).size());
  assertEquals(404,send("/api/feed/media/"+mediaId,"GET",b,null).statusCode());
 }

}
