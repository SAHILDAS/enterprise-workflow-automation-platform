package com.sahildas.workflow.platform.messaging;

import com.sahildas.workflow.platform.messaging.sns.SnsEventPublisher;
import com.sahildas.workflow.platform.outbox.EventPublisher;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.AwsCredentialsProvider;
import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.awscore.client.builder.AwsClientBuilder;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.sns.SnsClient;
import software.amazon.awssdk.services.sqs.SqsClient;

import java.net.URI;

/**
 * SNS/SQS clients for {@code platform.messaging.broker=sns}. In AWS, credentials and region
 * come from the SDK default chain (the EC2 instance role); the endpoint and static keys exist
 * only for local emulators.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "platform.messaging", name = "broker", havingValue = "sns")
public class AwsMessagingConfiguration {

    @Bean(destroyMethod = "close")
    SnsClient snsClient(MessagingProperties properties) {
        return configure(SnsClient.builder(), properties.getAws()).build();
    }

    @Bean(destroyMethod = "close")
    SqsClient sqsClient(MessagingProperties properties) {
        return configure(SqsClient.builder(), properties.getAws()).build();
    }

    @Bean
    EventPublisher snsEventPublisher(SnsClient sns, MessagingProperties properties) {
        return new SnsEventPublisher(sns, properties.getSns());
    }

    private static <B extends AwsClientBuilder<B, ?>> B configure(B builder, MessagingProperties.Aws aws) {
        if (!aws.getRegion().isBlank()) {
            builder.region(Region.of(aws.getRegion()));
        }
        if (!aws.getEndpoint().isBlank()) {
            builder.endpointOverride(URI.create(aws.getEndpoint()));
        }
        builder.credentialsProvider(credentials(aws));
        return builder;
    }

    private static AwsCredentialsProvider credentials(MessagingProperties.Aws aws) {
        if (!aws.getAccessKey().isBlank() && !aws.getSecretKey().isBlank()) {
            return StaticCredentialsProvider.create(AwsBasicCredentials.create(aws.getAccessKey(), aws.getSecretKey()));
        }
        return DefaultCredentialsProvider.builder().build();
    }
}
