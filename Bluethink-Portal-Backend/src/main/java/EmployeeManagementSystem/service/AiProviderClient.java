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
  AgentCall call=agentCall(messages,tools,false,false);
  return post(call.endpoint(),call.key(),call.body());
 }
 private record AgentCall(String endpoint,String key,Map<String,Object> body){}
 /** The model that can look at photos (Groq: Llama 4 Scout by default). */
 public String visionModel(){
  return "groq".equals(provider())?env.getProperty("bluethink.ai.groq-vision-model","meta-llama/llama-4-scout-17b-16e-instruct")
      :env.getProperty("bluethink.ai.openai-model","");
 }
 private AgentCall agentCall(List<Map<String,Object>> messages,List<Map<String,Object>> tools,boolean stream,boolean vision){
  if(!agentEnabled())throw unavailable("The AI agent is not switched on");
  boolean groq="groq".equals(provider());
  String key=env.getProperty(groq?"bluethink.ai.groq-key":"bluethink.ai.openai-key","");
  String model=vision?visionModel():groq?env.getProperty("bluethink.ai.groq-model","llama-3.3-70b-versatile"):env.getProperty("bluethink.ai.openai-model","");
  if(key.isBlank()||model.isBlank())throw unavailable("AI provider credentials are not configured");
  Map<String,Object> body=new java.util.LinkedHashMap<>();
  body.put("model",model);body.put("messages",messages);
  body.put(groq?"max_tokens":"max_completion_tokens",Math.max(512,Math.min(4096,env.getProperty("bluethink.ai.agent-max-output-tokens",Integer.class,2048))));
  // Reasoning models spend output tokens on thinking; keep it short for a chat reply.
  if(model.startsWith("openai/gpt-oss"))body.put("reasoning_effort","low");
  // Low randomness: answers must follow the looked-up records.
  body.put("temperature",0.2);
  if(tools!=null&&!tools.isEmpty()){body.put("tools",tools);body.put("tool_choice","auto");}
  if(stream)body.put("stream",true);
  return new AgentCall(groq?"https://api.groq.com/openai/v1/chat/completions":"https://api.openai.com/v1/chat/completions",key,body);
 }
 /**
  * The same call as chatCompletion, streamed: answer text is handed to onText as it arrives, tool calls are
  * collected. Returns the assembled reply in the non-streamed shape, so callers handle both alike.
  */
 public JsonNode streamChatCompletion(List<Map<String,Object>> messages,List<Map<String,Object>> tools,java.util.function.Consumer<String> onText){
  return streamChatCompletion(messages,tools,onText,false);
 }
 /** As above; with vision the photo-reading model answers (messages may then hold image parts). */
 public JsonNode streamChatCompletion(List<Map<String,Object>> messages,List<Map<String,Object>> tools,java.util.function.Consumer<String> onText,boolean vision){
  AgentCall call=agentCall(messages,tools,true,vision);
  if(call.key().isBlank())throw new AiProviderFailure(AiProviderFailure.Kind.CONFIGURATION);
  ScheduledExecutorService watchdog=null;
  try{
   byte[] payload=json.writeValueAsBytes(call.body());
   Duration limit=AiExternalRequestBudget.limit(Duration.ofSeconds(requestTimeoutSeconds(call.endpoint())));
   var req=HttpRequest.newBuilder(URI.create(call.endpoint())).timeout(limit).header("Authorization","Bearer "+call.key())
       .header("Content-Type","application/json").header("Accept","text/event-stream").POST(HttpRequest.BodyPublishers.ofByteArray(payload)).build();
   HttpResponse<InputStream> response=client.send(req,HttpResponse.BodyHandlers.ofInputStream());
   InputStream in=response.body();
   if(response.statusCode()!=200){in.close();throw AiProviderFailure.fromHttp(response.statusCode());}
   // A stalled stream must not hold the request thread: close it when the whole reply runs past the time left for this request.
   watchdog=Executors.newSingleThreadScheduledExecutor(r->{Thread t=new Thread(r,"ai-stream-watchdog");t.setDaemon(true);return t;});
   AtomicBooleanHolder expired=new AtomicBooleanHolder();
   watchdog.schedule(()->{expired.value=true;try{in.close();}catch(IOException ignored){}},limit.toMillis(),TimeUnit.MILLISECONDS);
   StreamAssembler assembler=new StreamAssembler(json,onText);
   try(BufferedReader reader=new BufferedReader(new InputStreamReader(in,java.nio.charset.StandardCharsets.UTF_8))){
    String line;
    while((line=reader.readLine())!=null){
     if(!line.startsWith("data:"))continue;
     String data=line.substring(5).trim();
     if(data.equals("[DONE]"))break;
     if(data.isEmpty())continue;
     assembler.accept(data);
    }
   }catch(IOException e){
    if(expired.value)throw new AiProviderFailure(AiProviderFailure.Kind.TIMEOUT);
    throw e;
   }
   return assembler.result();
  }catch(InterruptedException e){
   Thread.currentThread().interrupt();
   throw new AiProviderFailure(AiProviderFailure.Kind.INTERRUPTED);
  }catch(BadStream|IllegalArgumentException e){
   throw new AiProviderFailure(AiProviderFailure.Kind.INVALID_RESPONSE);
  }catch(IOException e){
   throw AiProviderFailure.fromTransport(e);
  }finally{
   if(watchdog!=null)watchdog.shutdownNow();
  }
 }
 /** Speech to text with Groq Whisper, for the microphone button. The audio is not kept. */
 public String transcribe(byte[] audio,String filename,String contentType,String language){
  if(!cloudApproved())throw unavailable("Voice input needs the approved AI provider");
  if(!"groq".equals(provider()))throw unavailable("Voice input is available with Groq only");
  String key=env.getProperty("bluethink.ai.groq-key","");
  if(key.isBlank())throw new AiProviderFailure(AiProviderFailure.Kind.CONFIGURATION);
  if(audio==null||audio.length==0||audio.length>15*1024*1024)throw new IllegalArgumentException("Recording is empty or too long.");
  String endpoint="https://api.groq.com/openai/v1/audio/transcriptions";
  String boundary="----BlueThink"+java.util.UUID.randomUUID().toString().replace("-","");
  ByteArrayOutputStream body=new ByteArrayOutputStream();
  java.util.function.BiConsumer<String,String> field=(name,value)->body.writeBytes(("--"+boundary+"\r\nContent-Disposition: form-data; name=\""+name+"\"\r\n\r\n"+value+"\r\n").getBytes(java.nio.charset.StandardCharsets.UTF_8));
  field.accept("model",env.getProperty("bluethink.ai.groq-transcribe-model","whisper-large-v3"));
  // A short hint of the words people use here helps Whisper with Hindi, Hinglish and HR terms.
  field.accept("prompt","BlueThink HR portal. Chutti, leave, casual leave, sick leave, attendance, timesheet, payslip, salary, apply kar do, kal, parso, reason, family function, Company Feed.");
  field.accept("response_format","json");
  field.accept("temperature","0");
  if(language!=null&&language.matches("[a-z]{2}"))field.accept("language",language);
  String safeName=(filename==null||!filename.matches("[A-Za-z0-9._-]{1,60}"))?"speech.webm":filename;
  String safeType=(contentType==null||!contentType.matches("audio/[a-z0-9.+-]{1,40}(;.*)?"))?"audio/webm":contentType.split(";")[0];
  body.writeBytes(("--"+boundary+"\r\nContent-Disposition: form-data; name=\"file\"; filename=\""+safeName+"\"\r\nContent-Type: "+safeType+"\r\n\r\n").getBytes(java.nio.charset.StandardCharsets.UTF_8));
  body.writeBytes(audio);
  body.writeBytes(("\r\n--"+boundary+"--\r\n").getBytes(java.nio.charset.StandardCharsets.UTF_8));
  try{
   Duration limit=Duration.ofSeconds(groqTimeoutSeconds());
   var req=HttpRequest.newBuilder(URI.create(endpoint)).timeout(limit).header("Authorization","Bearer "+key)
       .header("Content-Type","multipart/form-data; boundary="+boundary).POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray())).build();
   var pending=client.sendAsync(req,info->new BoundedBody());
   HttpResponse<byte[]> response;
   try{response=pending.get(limit.toNanos(),TimeUnit.NANOSECONDS);}
   catch(TimeoutException|InterruptedException e){pending.cancel(true);throw e;}
   if(response.statusCode()!=200)throw AiProviderFailure.fromHttp(response.statusCode());
   String text=json.readTree(response.body()).path("text").asText("").strip();
   return text;
  }catch(InterruptedException e){
   Thread.currentThread().interrupt();
   throw new AiProviderFailure(AiProviderFailure.Kind.INTERRUPTED);
  }catch(ExecutionException|TimeoutException e){
   throw AiProviderFailure.fromTransport(e);
  }catch(IOException e){
   throw new AiProviderFailure(AiProviderFailure.Kind.INVALID_RESPONSE);
  }
 }
 private static final class AtomicBooleanHolder{volatile boolean value;}
 /** A reply that arrived but could not be read, as opposed to a broken connection. */
 static final class BadStream extends IOException{BadStream(String m){super(m);}}
 /** Builds one reply from streamed chunks: text is passed on at once, tool-call pieces are joined by index. */
 static final class StreamAssembler{
  private static final int MAX_CHARS=200_000;
  private final ObjectMapper json;private final java.util.function.Consumer<String> onText;
  private final StringBuilder content=new StringBuilder();
  private final java.util.TreeMap<Integer,String[]> calls=new java.util.TreeMap<>();
  StreamAssembler(ObjectMapper json,java.util.function.Consumer<String> onText){this.json=json;this.onText=onText==null?t->{}:onText;}
  void accept(String data)throws IOException{
   JsonNode chunk;
   try{chunk=json.readTree(data);}catch(IOException e){throw new BadStream("Invalid stream chunk");}
   if(chunk==null||!chunk.isObject())throw new BadStream("Invalid stream chunk");
   if(chunk.has("error"))throw new BadStream("Provider stream error");
   JsonNode delta=chunk.path("choices").path(0).path("delta");
   String text=delta.path("content").isTextual()?delta.path("content").asText():"";
   if(!text.isEmpty()){
    if(content.length()+text.length()>MAX_CHARS)throw new BadStream("AI response exceeded the limit");
    content.append(text);onText.accept(text);
   }
   for(JsonNode piece:delta.path("tool_calls")){
    int index=piece.path("index").asInt(calls.size());
    String[] call=calls.computeIfAbsent(index,i->new String[]{"","",""});
    if(piece.path("id").isTextual())call[0]=piece.path("id").asText();
    JsonNode fn=piece.path("function");
    if(fn.path("name").isTextual())call[1]=call[1]+fn.path("name").asText();
    if(fn.path("arguments").isTextual())call[2]=call[2]+fn.path("arguments").asText();
    if(call[2].length()>MAX_CHARS)throw new BadStream("Tool call exceeded the limit");
   }
  }
  JsonNode result(){
   var message=json.createObjectNode();
   message.put("content",content.toString());
   if(!calls.isEmpty()){
    var list=message.putArray("tool_calls");
    for(String[] call:calls.values()){
     var c=list.addObject();c.put("id",call[0]);c.put("type","function");
     var fn=c.putObject("function");fn.put("name",call[1]);fn.put("arguments",call[2]);
    }
   }
   var root=json.createObjectNode();root.putArray("choices").addObject().set("message",message);
   return root;
  }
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
