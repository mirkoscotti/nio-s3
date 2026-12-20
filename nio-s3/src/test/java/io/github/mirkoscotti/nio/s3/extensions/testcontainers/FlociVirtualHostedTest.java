package io.github.mirkoscotti.nio.s3.extensions.testcontainers;

import java.net.URI;
import java.util.concurrent.CompletableFuture;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import io.floci.testcontainers.FlociContainer;

import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.async.AsyncRequestBody;
import software.amazon.awssdk.core.async.AsyncResponseTransformer;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3AsyncClient;

@Testcontainers
class FlociVirtualHostedTest
{

	private static final int PORT = 4566;

	private static final String BUCKET = "demo-bucket";

	private static final String KEY = "hello.txt";

	private static final String CONTENT = "hello from Floci";

	@Container
	private static final FlociContainer FLOCI = new FlociContainer();

	private static S3AsyncClient s3;

	@BeforeAll
	static void init()
	{
		s3 = S3AsyncClient.builder()
						  // The bucket becomes a subdomain: demo-bucket.localhost.floci.io
						  .endpointOverride(URI.create("http://localhost.floci.io:" + FLOCI.getMappedPort(PORT)))
						  .region(Region.of(FLOCI.getRegion()))
						  .credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create(FLOCI.getAccessKey(),
																										   FLOCI.getSecretKey())))
						  .build();
	}

	@AfterAll
	static void close()
	{
		s3.close();
	}

	@Test
	@DisplayName("Writes and reads an object using virtual-hosted style")
	void roundTrip()
	{
		String actual = s3.createBucket(b -> b.bucket(BUCKET))
						  .thenCompose(item -> put())
						  .thenCompose(item -> get())
						  .join();

		Assertions.assertEquals(CONTENT, actual);
	}

	private static CompletableFuture<?> put()
	{
		return s3.putObject(p -> p.bucket(BUCKET).key(KEY), AsyncRequestBody.fromString(CONTENT));
	}

	private static CompletableFuture<String> get()
	{
		return s3.getObject(g -> g.bucket(BUCKET).key(KEY), AsyncResponseTransformer.toBytes())
				 .thenApply(r -> r.asUtf8String());
	}
}
