package io.github.mirkoscotti.nio.s3.operations;

import java.net.URI;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import io.github.mirkoscotti.nio.s3.extensions.testcontainers.FlociS3Container;

/**
 * @author mirko.scotti
 * @version Dec 17, 2025
 */
@Testcontainers
class IamConnectorIT
{

	private static final String READ_USER = "read-user";

	private static final String WRITE_USER = "write-user";

	private static final String TEST_BUCKET = "test-bucket";

	private static final String TEST_FILE = "test-file.txt";

	private static final String TEST_DIRECTORY = "test-directory";

	@Container
	@SuppressWarnings("resource")
	private static final FlociS3Container CONTAINER = new FlociS3Container().withReadOnlyUser(READ_USER)
																			.withUser(WRITE_USER)
																			.withBucket(TEST_BUCKET);

	@Test
	void permissionDeniedOnFileTest()
	{
		var readArn = CONTAINER.arn(READ_USER);
		var result = IamConnector.create()
								 .withEndpoint(URI.create(CONTAINER.getEndpoint()))
								 .withRegion(CONTAINER.getRegion())
								 .withCredentials(CONTAINER.getAccessKey(READ_USER),
												  CONTAINER.getSecretKey(READ_USER))
								 .build()
								 .filePermission(readArn, TEST_BUCKET, TEST_FILE);
		Assertions.assertNotNull(result);
	}

	@Test
	@Disabled("Waiting for LocalStack bug fix.")
	void permissionAllowedOnFileTest()
	{
		/*
		 * This test cannot be performed until the bug reported here is fixed:
		 * https://github.com/localstack/localstack/issues/13073
		 */
		var readArn = CONTAINER.arn(WRITE_USER);
		var result = IamConnector.create()
								 .withEndpoint(URI.create(CONTAINER.getEndpoint()))
								 .withRegion(CONTAINER.getRegion())
								 .withCredentials(CONTAINER.getAccessKey(WRITE_USER),
												  CONTAINER.getSecretKey(WRITE_USER))
								 .build()
								 .filePermission(readArn, TEST_BUCKET, TEST_FILE);
		Assertions.assertNull(result);
	}

	@Test
	void permissionDeniedOnDirectoryTest()
	{
		var readArn = CONTAINER.arn(READ_USER);
		var result = IamConnector.create()
								 .withEndpoint(URI.create(CONTAINER.getEndpoint()))
								 .withRegion(CONTAINER.getRegion())
								 .withCredentials(CONTAINER.getAccessKey(READ_USER),
												  CONTAINER.getSecretKey(READ_USER))
								 .build()
								 .directoryPermission(readArn, TEST_BUCKET, TEST_DIRECTORY);
		Assertions.assertNotNull(result);
	}
}
