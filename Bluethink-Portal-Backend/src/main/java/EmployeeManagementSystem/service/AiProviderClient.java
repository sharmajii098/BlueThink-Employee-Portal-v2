package EmployeeManagementSystem.service;
import org.springframework.stereotype.Service;
import org.springframework.core.env.Environment;
import com.fasterxml.jackson.databind.*;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.*;
import java.io.*;
import java.nio.ByteBuffer;
import java.util.concurrent.*;
import java.util.concurrent.Flow;
/** Opt-in external providers. No payload logging, redirects, arbitrary endpoints or silent cloud fallback. */
@Service public class AiProviderClient {
 private final Environment env;private final ObjectMapper json=new ObjectMapper();
 private final HttpClient client=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).followRedirects(HttpClient.Redirect.NEVER).build();
 private final AiModelCircuitBreaker jinaCircuit;

 public AiProviderClient(Environment env){
   this.env=env;
   this.jinaCircuit=new AiModelCircuitBreaker(3,30);
 }

 public AiModelCircuitBreaker.Snapshot jinaCircuitSnapshot(){
   return jinaCircuit.snapshot();
 }

 private int jinaTimeoutSeconds(){
   return env.getProperty(
       "bluethink.ai.jina-timeout-seconds",
       Integer.class,
       cloudTimeoutSeconds()
   );
 }
 @jakarta.annotation.PostConstruct public void validateConfiguration(){
   validateEmbeddingProfile();
   if(jinaTimeoutSeconds()<5||jinaTimeoutSeconds()>120)
     throw new IllegalStateException(
       "Jina AI timeout must be between 5 and 120 seconds");
  if(cloudTimeoutSeconds()<5||cloudTimeoutSeconds()>120)throw new IllegalStateException("Cloud AI timeout must be 5–120 seconds");
  if(groqTimeoutSeconds()<5||groqTimeoutSeconds()>120)throw new IllegalStateException("Groq AI timeout must be 5–120 seconds");
  if(!Set.of("groq","openai").contains(provider()))
    throw new IllegalStateException("AI provider must be groq or openai");
  if(cloudApproved()){
     if("groq".equals(provider()) &&
        env.getProperty("bluethink.ai.groq-key","").isBlank()){
       throw new IllegalStateException(
          "Approved Groq inference requires credentials");
     }

     if("openai".equals(provider())){
       if(env.getProperty("bluethink.ai.openai-key","").isBlank()){
          throw new IllegalStateException(
             "Approved OpenAI inference requires credentials");
       }

       if(env.getProperty("bluethink.ai.openai-model","").isBlank()){
          throw new IllegalStateException(
             "Approved OpenAI inference requires a configured model");
       }
     }
   }
  if(env.getProperty("bluethink.ai.knowledge-enabled",Boolean.class,false)&&(!cloudApproved()||env.getProperty("bluethink.ai.jina-key","").isBlank()))throw new IllegalStateException("Knowledge search requires external-data approval and Jina credentials");
 }
 private int cloudTimeoutSeconds(){return env.getProperty("bluethink.ai.cloud-timeout-seconds",Integer.class,35);}
 private int groqTimeoutSeconds(){return env.getProperty("bluethink.ai.groq-timeout-seconds",Integer.class,cloudTimeoutSeconds());}
 // Groq interactive requests can use a shorter deadline without affecting Jina indexing.
 int requestTimeoutSeconds(String endpoint){
   if("https://api.jina.ai/v1/embeddings".equals(endpoint))
     return jinaTimeoutSeconds();
  return "https://api.groq.com/openai/v1/chat/completions".equals(endpoint)?groqTimeoutSeconds():cloudTimeoutSeconds();
 }
 public String provider(){return env.getProperty("bluethink.ai.provider","groq").toLowerCase(Locale.ROOT);}
 /** Conversational agent: explicitly switched on, approved for external processing and not limited to a fixed question list. */
 public boolean agentEnabled(){
  return env.getProperty("bluethink.ai.agent-enabled",Boolean.class,false)&&cloudApproved()
      &&!env.getProperty("bluethink.ai.restricted-questions",Boolean.class,false);
 }
 /** One chat completion with optional tools, for the agent. Messages are already privacy-checked by the caller. */
 public JsonNode chatCompletion(List<Map<String,Object>> messages,List<Map<String,Object>> tools){
  if(!agentEnabled())throw unavailable("The AI agent is not switched on");
  boolean groq="groq".equals(provider());
  String key=env.getProperty(groq?"bluethink.ai.groq-key":"bluethink.ai.openai-key","");
  String model=groq?env.getProperty("bluethink.ai.groq-model","llama-3.3-70b-versatile"):env.getProperty("bluethink.ai.openai-model","");
  if(key.isBlank()||model.isBlank())throw unavailable("AI provider credentials are not configured");
  Map<String,Object> body=new java.util.LinkedHashMap<>();
  body.put("model",model);body.put("messages",messages);
  body.put(groq?"max_tokens":"max_completion_tokens",Math.max(512,Math.min(4096,env.getProperty("bluethink.ai.agent-max-output-tokens",Integer.class,2048))));
  // Reasoning models spend output tokens on thinking; keep it short for a chat reply.
  if(model.startsWith("openai/gpt-oss"))body.put("reasoning_effort","low");
  // Low randomness: answers must follow the looked-up records.
  body.put("temperature",0.2);
  if(tools!=null&&!tools.isEmpty()){body.put("tools",tools);body.put("tool_choice","auto");}
  return post(groq?"https://api.groq.com/openai/v1/chat/completions":"https://api.openai.com/v1/chat/completions",key,body);
 }
 public boolean cloudApproved(){return env.getProperty("bluethink.ai.external-data-approved",Boolean.class,false);}
 public boolean knowledgeEnabled(){return env.getProperty("bluethink.ai.knowledge-enabled",Boolean.class,false)&&cloudApproved();}
 public String embeddingModel(){
   return env.getProperty(
       "bluethink.ai.jina-model",
       "jina-embeddings-v3");
 }

 public int embeddingDimensions(){
   return switch(embeddingModel()){
     case "jina-embeddings-v3" -> 512;
     case "jina-embeddings-v5-omni-small" -> 1024;
     default -> throw new IllegalStateException(
         "Unsupported Jina embedding model");
   };
 }

 private void validateEmbeddingProfile(){
   int dimensions=embeddingDimensions();

   String vectorStore=env.getProperty(
       "bluethink.ai.vector-store","mysql");

   if(dimensions!=512
       && !"mysql".equalsIgnoreCase(vectorStore)
       && !"mariadb".equalsIgnoreCase(vectorStore)){
     throw new IllegalStateException(
         "1024-dimensional embeddings require MySQL or MariaDB knowledge storage");
   }
 }
 private void requireAuthorizedQuestion(String question) {
    if (!env.getProperty(
        "bluethink.ai.restricted-questions", Boolean.class, false)) {
        return;
    }

    EmployeeManagementSystem.aiservice.AiPrivacyGuard
        .requireSafe(question);

    String normalized = question.trim()
        .toLowerCase(Locale.ROOT)
        .replaceAll("\\s+", " ")
        .replaceAll("[?.!]+$", "")
        .trim();

    String configured = env.getProperty(
        "bluethink.ai.allowed-questions",
        "what is artificial intelligence|"
        + "what is machine learning|"
        + "explain artificial intelligence|"
        + "explain machine learning|"
        + "what is human resource management|"
        + "what is payroll|"
        + "what is a timesheet|"
        + "what is employee attendance|"
        + "what is annual leave|"
        + "attendance policy|"
        + "leave policy|"
        + "working hours policy|"
        + "workplace procedures|"
        + "what is the synthetic acceptance code"
    );

    boolean permitted = Arrays.stream(configured.split("\\|"))
        .map(s -> s.trim().toLowerCase(Locale.ROOT))
        .anyMatch(normalized::equals);

    if (!permitted) {
        throw new org.springframework.web.server.ResponseStatusException(
            org.springframework.http.HttpStatus.BAD_REQUEST,
            "This question is not authorized for external AI. "
            + "Use a permitted general topic or local portal query.");
    }
}

public String complete(String system,String question){

   if(!cloudApproved())
      throw unavailable("External AI requires explicit company approval");

   return switch(provider()){
      case "groq" -> {
         if(env.getProperty("bluethink.ai.groq-key","").isBlank())
            throw unavailable("Groq AI credentials are not configured");

         requireAuthorizedQuestion(question);
          yield completeGroq(system,question);
      }
      case "openai" -> { requireAuthorizedQuestion(question); yield completeOpenAi(system,question); }
      default -> throw unavailable("AI provider is not supported");
   };
 }

 private String completeOpenAi(String system,String question){

   String key=env.getProperty("bluethink.ai.openai-key","");

   if(key.isBlank())
      throw unavailable("OpenAI credentials are not configured");

   String model=env.getProperty("bluethink.ai.openai-model","");

   if(model.isBlank())
      throw unavailable("OpenAI model is not configured");

   system=EmployeeManagementSystem.aiservice.AiPromptPolicy.protect(system);

   EmployeeManagementSystem.aiservice.AiPrivacyGuard.requireSafe(system);
   EmployeeManagementSystem.aiservice.AiPrivacyGuard.requireSafe(question);

   JsonNode result=post(
      "https://api.openai.com/v1/chat/completions",
      key,
      Map.of(
         "model",model,
         "messages",List.of(
            Map.of("role","system","content",system),
            Map.of("role","user","content",question)
         ),
         "max_completion_tokens",
         Math.max(64,Math.min(1024,
            env.getProperty("bluethink.ai.max-output-tokens",
            Integer.class,360)))
      )
   );

   String answer=result.path("choices").path(0)
       .path("message").path("content").asText("");

   if(answer.isBlank())
      throw unavailable("AI returned an empty response");

   return answer;
 }

private String completeGroq(String system,String question){
   system = EmployeeManagementSystem.aiservice.AiPromptPolicy.protect(system);
   EmployeeManagementSystem.aiservice.AiPrivacyGuard.requireSafe(system);
   EmployeeManagementSystem.aiservice.AiPrivacyGuard.requireSafe(question);
  JsonNode result=post("https://api.groq.com/openai/v1/chat/completions",env.getProperty("bluethink.ai.groq-key",""),Map.of("model",env.getProperty("bluethink.ai.groq-model","llama-3.3-70b-versatile"),"messages",List.of(Map.of("role","system","content",system),Map.of("role","user","content",question)),"temperature",0.1,"max_completion_tokens",Math.max(64, Math.min(1024, env.getProperty("bluethink.ai.max-output-tokens",Integer.class,360)))));
  String answer=result.path("choices").path(0).path("message").path("content").asText("");if(answer.isBlank())throw unavailable("AI returned an empty response");return answer;
 }
 public List<double[]> embed(List<String> texts,boolean query){

   validateEmbeddingProfile();
   final int dimensions=embeddingDimensions();
   if(texts != null){
     for(String text : texts){
       EmployeeManagementSystem.aiservice.AiPrivacyGuard.requireSafe(text);
     }
   }
  if(!knowledgeEnabled())throw unavailable("Company knowledge is not enabled and approved");
   if(query && texts != null){
      for(String text : texts){
         requireAuthorizedQuestion(text);
      }
   }
  if(texts.isEmpty()||texts.size()>64)throw new IllegalArgumentException("Embedding batch must contain 1–64 passages");
  return jinaCircuit.execute(()->{
   JsonNode result=post("https://api.jina.ai/v1/embeddings",env.getProperty("bluethink.ai.jina-key",""),Map.of("model",embeddingModel(),"input",texts,"task",query?"retrieval.query":"retrieval.passage","dimensions",dimensions,"embedding_type","float"));
  List<double[]> vectors=new ArrayList<>(Collections.nCopies(texts.size(),null));
  for(JsonNode row:result.path("data")){int index=row.path("index").asInt(-1);JsonNode values=row.path("embedding");if(index<0||index>=texts.size()||vectors.get(index)!=null||values.size()!=dimensions)throw unavailable("Invalid embedding response");double[] vector=new double[dimensions];double norm=0;for(int i=0;i<dimensions;i++){if(!values.get(i).isNumber())throw unavailable("Invalid embedding number");vector[i]=values.get(i).asDouble();if(!Double.isFinite(vector[i]))throw unavailable("Invalid embedding number");norm+=vector[i]*vector[i];}if(norm==0||!Double.isFinite(norm))throw unavailable("Invalid embedding norm");vectors.set(index,vector);}
  if(vectors.stream().anyMatch(Objects::isNull))
     throw unavailable("Incomplete embedding response");
   return vectors;
   });
 }
 protected JsonNode post(String endpoint,String key,Object body){
  if(key.isBlank())throw new AiProviderFailure(AiProviderFailure.Kind.CONFIGURATION);
  try{
   byte[] payload=json.writeValueAsBytes(body);
   Duration requestTimeout=AiExternalRequestBudget.limit(
        Duration.ofSeconds(requestTimeoutSeconds(endpoint)));
   var req=HttpRequest.newBuilder(URI.create(endpoint)).timeout(requestTimeout).header("Authorization","Bearer "+key).header("Content-Type","application/json").POST(HttpRequest.BodyPublishers.ofByteArray(payload)).build();
   for(int attempt=0;attempt<1;attempt++){
    var pending=client.sendAsync(req, info -> new BoundedBody());
    HttpResponse<byte[]> response;
    try { response=pending.get(requestTimeout.toNanos(),TimeUnit.NANOSECONDS); }
    catch(TimeoutException|InterruptedException e){pending.cancel(true);throw e;}
    {
     // Fail fast on overload. The user can retry; do not double the interactive deadline.
     if(response.statusCode()!=200)throw AiProviderFailure.fromHttp(response.statusCode());
     try {
          JsonNode parsed=json.readTree(response.body());

          if(parsed==null || !parsed.isObject())
              throw new AiProviderFailure(
                  AiProviderFailure.Kind.INVALID_RESPONSE);

          return parsed;

      } catch(IOException ex) {

          throw new AiProviderFailure(
              AiProviderFailure.Kind.INVALID_RESPONSE);
      }
    }
   }
   throw unavailable("AI provider unavailable");
  }catch(InterruptedException e){

       Thread.currentThread().interrupt();

       throw new AiProviderFailure(
           AiProviderFailure.Kind.INTERRUPTED);

   }catch(ExecutionException|TimeoutException e){

       AiProviderFailure failure=
           AiProviderFailure.fromTransport(e);

       if(failure.kind()==
               AiProviderFailure.Kind.INTERRUPTED)
           Thread.currentThread().interrupt();

       throw failure;

   }catch(IOException|IllegalArgumentException e){

       throw new AiProviderFailure(
           AiProviderFailure.Kind.INVALID_RESPONSE);
   }
 }
 /** Cancels oversized bodies before accumulating more than 2 MB. */
 static final class BoundedBody implements HttpResponse.BodySubscriber<byte[]> {
  private final CompletableFuture<byte[]> result=new CompletableFuture<>();
  private final ByteArrayOutputStream bytes=new ByteArrayOutputStream();
  private Flow.Subscription subscription;
  public CompletionStage<byte[]> getBody(){return result;}
  public void onSubscribe(Flow.Subscription s){subscription=s;s.request(1);}
  public void onNext(List<ByteBuffer> buffers){
   for(ByteBuffer b:buffers){
    if(b.remaining()>2_000_000-bytes.size()){subscription.cancel();result.completeExceptionally(new IOException("AI response exceeded the limit"));return;}
    byte[] part=new byte[b.remaining()];b.get(part);bytes.writeBytes(part);
   }
   subscription.request(1);
  }
  public void onError(Throwable error){result.completeExceptionally(error);}
  public void onComplete(){result.complete(bytes.toByteArray());}
 }
 private AiModelUnavailableException unavailable(String message){return new AiModelUnavailableException(message,null);}
}
