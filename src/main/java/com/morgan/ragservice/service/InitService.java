package com.morgan.ragservice.service;

import io.qdrant.client.QdrantClient;
import io.qdrant.client.grpc.Collections;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.filter.FilterExpressionBuilder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ExecutionException;

@RequiredArgsConstructor
@Service
@Slf4j
public class InitService {

    /**
     * VectorStore的具体实现在依赖中,此处是qdrant
     *         <dependency>
     *             <groupId>org.springframework.ai</groupId>
     *             <artifactId>spring-ai-starter-vector-store-qdrant</artifactId>
     *         </dependency>
     */
    //向量数据库的抽象接口
    private final VectorStore vectorStore;
    @Value("classpath:${my.filepath}")
    private Resource txtSource;
    @Value("${my.vectorname}")
    private String myVectorName;
    @Value("${my.titlename}")
    private String titleName;
    //模型的单次处理文档最大数量,但我并没有找到所以设置为7
    private static final int BATCH_LIMIT=7;

    private List<List<Document>> splitIntoBatches(List<Document> documents, int batchSize) {
        List<List<Document>> batches = new ArrayList<>();
        for (int i = 0; i < documents.size(); i += batchSize) {
            int endIndex = Math.min(i + batchSize, documents.size());
            List<Document> batch = new ArrayList<>(documents.subList(i, endIndex));
            batches.add(batch);
        }
        return batches;
    }
    @EventListener(ApplicationReadyEvent.class)
    public  void initHandBook() throws IOException, ExecutionException, InterruptedException {
        //将文档内容按java的默认字符编码转化为字符串数据
        String script=txtSource.getContentAsString(Charset.defaultCharset());
        //获取第一行作为模块标题
        String firstLine = script.split("\\R", 2)[0];
        //构建搜索请求,在向量数据库中查找文档是否已存在,没找到返回空列表
        SearchRequest request=SearchRequest.builder()
                .filterExpression(new FilterExpressionBuilder().eq(titleName,firstLine).build())
                .query("").build();
        List<Document> documents = Optional.ofNullable(vectorStore.similaritySearch(request))
                .orElse(List.of());
        //若已存在则直接返回,若不存在才进行后续构建
        if(!documents.isEmpty())return;
        //Optional处理空值防止出现NullPointerException,vectorStore是一个抽象接口,依赖具体实现类,getNativeClient是获取向量数据库
        //这里的向量数据库实现是qdrant,在依赖中引入了
        Optional<QdrantClient> nativeClient=vectorStore.getNativeClient();
        if(nativeClient.isEmpty())return;
        // 为`title`字段添加索引：Qdrant 的title是「Payload 字段」（非向量字段，用于过滤 / 检索）
        // 如果不创建索引，查询时会全量扫描所有数据，效率极低
        nativeClient.get()
                .createPayloadIndexAsync(
                        myVectorName,//我的向量数据库名字
                        titleName,//要创建索引的字段
                        Collections.PayloadSchemaType.Keyword,//title字段为字符串,需要精确比较
                        null,//额外参数
                        true,//是否等待索引创建完成
                        null,//是否按该字段排序
                        null//超时时间(null表示使用默认时间
                                 )
                .get();
        // 把文本按照空行分割成多个独立段
        String[] splitParts = script.split("\\r?\\n\\s*\\r?\\n");
        List<Document> docs = new ArrayList<>();
        // Map.of(titleName, title)）：元数据（Payload 字段），非向量数据，用于后续过滤 / 查询
        for (String info : splitParts) {
            //限制最多分两段,这样会找到第一个换行符之后直接返回然后取第一段,否则会按换行符全分割然后取
            var title = info.split("\\R", 2)[0];
            var doc = new Document(info, Map.of(titleName, title));
            docs.add(doc);
        }
        List<List<Document>> batches = splitIntoBatches(docs,BATCH_LIMIT);
        for (int i = 0; i < batches.size(); i++) {
            List<Document> batch = batches.get(i);
            log.info("提交第 {} 批Document，数量：{}", i + 1, batch.size());
            vectorStore.add(batch);
        }
    }
}
