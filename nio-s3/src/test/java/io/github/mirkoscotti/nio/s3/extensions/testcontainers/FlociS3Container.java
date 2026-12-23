package io.github.mirkoscotti.nio.s3.extensions.testcontainers;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.SequencedMap;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import jakarta.json.bind.JsonbBuilder;

import org.junit.jupiter.api.Assertions;
import org.testcontainers.images.builder.Transferable;
import org.testcontainers.utility.MountableFile;

import io.floci.testcontainers.FlociContainer;
import io.github.mirkoscotti.nio.s3.records.ObjectAttributes;
import io.github.mirkoscotti.nio.s3.records.ObjectParts;

import software.amazon.awssdk.regions.Region;

/**
 * @author mirko.scotti
 * @version Dec 20, 2026
 */
public class FlociS3Container
	extends FlociContainer
{

	private static final String FLOCI = "floci";

	private static final String IMAGE_NAME = "%1$s/%1$s:2.7.0-compat".formatted(FLOCI);

	private static final String DEFAULT_CREDENTIAL = "test";

	private static final String INITIALIZATION_FILE = "/etc/floci/init/ready.d/init-s3.sh";

	private static final String AWS_CREDENTIALS_FILE = "/tmp/aws/credentials";

	private static final String LOCAL_CERTIFICATE_PATH = "io/github/mirkoscotti/nio/s3/crt";

	private static final String PRIVATE_KEY = LOCAL_CERTIFICATE_PATH.concat("/server.key");

	private static final String PUBLIC_KEY = LOCAL_CERTIFICATE_PATH.concat("/server.crt");

	private static final String SERVER_PRIVATE_KEY = "/certs/server.key";

	private static final String SERVER_PUBLIC_KEY = "/certs/server.crt";

	private static final String AWS_COMMAND = "aws --endpoint-url http://localhost:4566 ";

	private static final String PROFILE_TEMPLATE = """
		[%s]
		aws_access_key_id = %s
		aws_secret_access_key = %s

		""";

	private static final String IAM_POLICY_FILE = "/tmp/iam-policy.json";

	private static final String BUCKET_POLICY_FILE = "/tmp/bucket-policy.json";

	private static final String READ_ONLY_POLICY = """
		{
		    "Version": "2012-10-17",
		    "Statement": [
		        {
		            "Effect": "Allow",
		            "Principal": "*",
		            "Action": [
		                "s3:GetObject",
		                "s3:ListBucket",
		                "s3:GetObjectVersion",
		                "s3:GetBucketLocation",
		                "s3:GetObjectTagging",
		                "s3:GetBucketPolicy",
		                "s3:GetBucketAcl",
		                "s3:GetObjectAcl"
		            ],
		            "Resource": [
		                "arn:aws:s3:::%1$s",
		                "arn:aws:s3:::%1$s/*"
		            ]
		        }
		    ]
		}
		""";

	private static final String WRITE_POLICY = """
		{
		    "Version": "2012-10-17",
		    "Statement": [
		        {
		            "Effect": "Allow",
		            "Action": [
		                "s3:PutObject",
		                "s3:DeleteObject",
		                "s3:GetObject",
		                "s3:ListBucket"
		            ],
		            "Resource": [
		                "arn:aws:s3:::*",
		                "arn:aws:s3:::*/*"
		            ]
		        }
		    ]
		}
		""";

	private static final String GENERIC_COMMAND = """
		#!/bin/sh
		%s
		""";

	private static final String CREATE_USER_COMMAND = AWS_COMMAND.concat("iam create-user --user-name %s");

	private static final String PUT_USER_POLICY_COMMAND = AWS_COMMAND.concat("iam put-user-policy --user-name %%s --policy-name %%s --policy-document file://%s".formatted(IAM_POLICY_FILE));

	private static final String LIST_USERS_COMMAND = AWS_COMMAND.concat("iam list-users --query 'Users[].UserName' --output text");

	private static final String GET_CALLER_IDENTITY_COMMAND = AWS_COMMAND.concat("sts get-caller-identity --profile %s --query Arn --output text");

	private static final String CREATE_ACCESS_KEY_COMMAND = AWS_COMMAND.concat("iam create-access-key --user-name %s --query 'AccessKey.[AccessKeyId,SecretAccessKey]' --output text");

	private static final String CREATE_BUCKET_COMMAND = AWS_COMMAND.concat("s3api create-bucket --bucket %s");

	private static final String CREATE_BUCKET_COMMAND_IN_DIFFERENT_REGION = CREATE_BUCKET_COMMAND.formatted(" --region %1$s --create-bucket-configuration LocationConstraint=%1$s");

	private static final String PUT_BUCKET_PUBLIC_ACCESS_BLOCK_COMMAND = AWS_COMMAND.concat("""
		s3api put-public-access-block \
		--bucket %s \
		--public-access-block-configuration \
		'{"BlockPublicAcls":false,"IgnorePublicAcls":true,"BlockPublicPolicy":false,"RestrictPublicBuckets":false}'
		""");

	private static final String PUT_BUCKET_OWNERSHIP_CONTROLS_COMMAND = AWS_COMMAND.concat("""
		s3api put-bucket-ownership-controls \
		--bucket %s \
		--ownership-controls Rules=[{ObjectOwnership=ObjectWriter}]
		""");

	private static final String HEAD_BUCKET_COMMAND = AWS_COMMAND.concat("s3api head-bucket --bucket %s");

	private static final String PROFILED_HEAD_BUCKET_COMMAND = AWS_COMMAND.concat("s3api head-bucket --profile %s --bucket %s");

	private static final String DELETE_BUCKET_COMMAND = AWS_COMMAND.concat("s3api delete-bucket --bucket %s");

	private static final String PUT_BUCKET_POLICY_COMMAND = AWS_COMMAND.concat("s3api put-bucket-policy --bucket %%s --policy file://%s".formatted(BUCKET_POLICY_FILE));

	private static final String GET_BUCKET_POLICY_COMMAND = AWS_COMMAND.concat("s3api get-bucket-policy --bucket %s");

	private static final String DELETE_BUCKET_POLICY_COMMAND = AWS_COMMAND.concat("s3api delete-bucket-policy --bucket %s");

	private static final String DELETE_POLICY_FILE_COMMAND = "rm -f %s".formatted(BUCKET_POLICY_FILE);

	private static final String PUT_BUCKET_ACL_COMMAND = AWS_COMMAND.concat("s3api put-bucket-acl --bucket %s --acl %s");

	private static final String PUT_OBJECT_COMMAND = AWS_COMMAND.concat("s3api put-object --bucket %s --key %s");

	private static final String PUT_OBJECT_WITH_TEXT_COMMAND = AWS_COMMAND.concat("s3api put-object --bucket %s --key %s --body %s");

	private static final String HEAD_OBJECT_COMMAND = AWS_COMMAND.concat("s3api head-object --bucket %s --key %s");

	private static final String GET_OBJECT_COMMAND = AWS_COMMAND.concat("s3api get-object --bucket %s --key %s %s");

	private static final String GET_OBJECT_ATTRIBUTES_COMMAND = AWS_COMMAND.concat("s3api get-object-attributes --bucket %s --key %s --object-attributes Checksum ObjectSize ObjectParts");

	private static final String LIST_OBJECTS_COMMAND = AWS_COMMAND.concat("s3api list-objects-v2 --bucket %s --query Contents[*].Key --output text");

	private static final String DELETE_OBJECT_COMMAND = AWS_COMMAND.concat("s3api delete-object --bucket %s --key %s");

	private static final String LAST_MODIFIED_OPTIONS = " --query LastModified --output text";

	private static final String CHECKSUM_OPTION = " --checksum-algorithm SHA256";

	private static final String SPACE = " ";

	private final List<String> commands = new ArrayList<>();

	private final Map<String, String> accounts = new HashMap<>();

	private final Map<String, Credentials> credentials = new HashMap<>();

	public FlociS3Container()
	{
		super(IMAGE_NAME);
		withEnv("DEBUG", "1");
		withEnv("FLOCI_INIT_HOOKS_SHELL_EXECUTABLE", "/bin/sh");
		withEnv("FLOCI_INIT_HOOKS_TIMEOUT_SECONDS", "120");
		withEnv("FLOCI_PROTOCOLS_MAX_REQUEST_SIZE", "4096");
		withEnv("FLOCI_STORAGE_MODE", "persistent");
		withEnv("FLOCI_TLS_ENABLED", "true");
		withEnv("AWS_ACCESS_KEY_ID", DEFAULT_CREDENTIAL);
		withEnv("AWS_SECRET_ACCESS_KEY", DEFAULT_CREDENTIAL);
		withEnv("AWS_DEFAULT_REGION", getRegion());
		withEnv("AWS_SHARED_CREDENTIALS_FILE", AWS_CREDENTIALS_FILE);
		var mountableFile = MountableFile.forClasspathResource(PRIVATE_KEY, 0644);
		withCopyFileToContainer(mountableFile, SERVER_PRIVATE_KEY);
		mountableFile = MountableFile.forClasspathResource(PUBLIC_KEY, 0644);
		withCopyFileToContainer(mountableFile, SERVER_PUBLIC_KEY);
		withEnv("FLOCI_TLS_ENABLED", "true");
		withEnv("FLOCI_TLS_KEY_PATH", SERVER_PRIVATE_KEY);
		withEnv("FLOCI_TLS_CERT_PATH", SERVER_PUBLIC_KEY);
	}

	@Override
	public void start()
	{
		var command = commands.stream().collect(Collectors.joining("\n"));
		var script = GENERIC_COMMAND.formatted(command);
		var content = script.getBytes(StandardCharsets.UTF_8);
		withCopyToContainer(Transferable.of(content, 755), INITIALIZATION_FILE);
		super.start();
		createCredentials();
		createProfiles();
	}

	@Override
	public String getEndpoint()
	{
		return "http://localhost.floci.io:%d".formatted(getMappedPort(4566));
	}

	public FlociS3Container withUser(String user)
	{
		Objects.requireNonNull(user, () -> "Missing user.");
		commands.add(CREATE_USER_COMMAND.formatted(user));
		var policy = WRITE_POLICY.getBytes(StandardCharsets.UTF_8);
		withCopyToContainer(Transferable.of(policy), IAM_POLICY_FILE);
		commands.add(PUT_USER_POLICY_COMMAND.formatted(user, "bucket-write-policy"));
		return this;
	}

	public FlociS3Container withUser(String user, String accountId)
	{
		Objects.requireNonNull(user, () -> "Missing user.");
		Objects.requireNonNull(accountId, () -> "Missing account.");
		accounts.put(user, accountId);
		return withUser(user);
	}

	public FlociS3Container withReadOnlyUser(String user)
	{
		Objects.requireNonNull(user, () -> "Missing user.");
		commands.add(CREATE_USER_COMMAND.formatted(user));
		return this;
	}

	public FlociS3Container withBucket(String bucketName)
	{
		Objects.requireNonNull(bucketName, () -> "Missing bucket name.");
		commands.add(CREATE_BUCKET_COMMAND.formatted(bucketName));
		return this;
	}

	public String getAccessKey(String user)
	{
		return credentials.get(user).accessKey();
	}

	public String getSecretKey(String user)
	{
		return credentials.get(user).secretKey();
	}

	public String arn(String user)
	{
		String result = null;
		var command = GET_CALLER_IDENTITY_COMMAND.formatted(user);
		try
		{
			var output = execInContainer("sh", "-c", command);
			var message = "Failed to retrieve arn of user %s: %s.";
			Assertions.assertEquals(0,
									output.getExitCode(),
									message.formatted(user, output.getStderr()));
			result = output.getStdout().trim();
		}
		catch (InterruptedException x)
		{
			Thread.currentThread().interrupt();
			Assertions.fail(x);
		}
		catch (IOException x)
		{
			Assertions.fail(x);
		}
		return result;
	}

	public void createBucket(String bucketName)
	{
		createBucket(bucketName, null);
	}

	public void createBucket(String bucketName, Region region)
	{
		var command = region == null
			? CREATE_BUCKET_COMMAND.formatted(bucketName)
			: CREATE_BUCKET_COMMAND_IN_DIFFERENT_REGION.formatted(bucketName, region.toString());
		try
		{
			var output = execInContainer("sh", "-c", command);
			var message = "Failed to create bucket %s.";
			Assertions.assertEquals(0, output.getExitCode(), message.formatted(bucketName));
			command = PUT_BUCKET_PUBLIC_ACCESS_BLOCK_COMMAND.formatted(bucketName);
			output = execInContainer("sh", "-c", command);
			message = "Failed to configure public access block for bucket %s.";
			Assertions.assertEquals(0, output.getExitCode(), message.formatted(bucketName));
			command = PUT_BUCKET_OWNERSHIP_CONTROLS_COMMAND.formatted(bucketName);
			output = execInContainer("sh", "-c", command);
			message = "Failed to configure bucket ownership controls for bucket %s.";
			Assertions.assertEquals(0, output.getExitCode(), message.formatted(bucketName));
		}
		catch (InterruptedException x)
		{
			Thread.currentThread().interrupt();
			Assertions.fail(x);
		}
		catch (IOException x)
		{
			Assertions.fail(x);
		}
	}

	public boolean bucketExists(String bucketName)
	{
		var result = false;
		var command = HEAD_BUCKET_COMMAND.formatted(bucketName);
		try
		{
			var output = execInContainer(command.split(SPACE));
			result = output.getExitCode() == 0;
		}
		catch (InterruptedException x)
		{
			Thread.currentThread().interrupt();
			Assertions.fail(x);
		}
		catch (IOException x)
		{
			Assertions.fail(x);
		}
		return result;
	}

	public boolean bucketExists(String bucketName, String user)
	{
		var result = false;
		var command = PROFILED_HEAD_BUCKET_COMMAND.formatted(user, bucketName);
		try
		{
			var output = execInContainer(command.split(SPACE));
			result = output.getExitCode() == 0;
		}
		catch (InterruptedException x)
		{
			Thread.currentThread().interrupt();
			Assertions.fail(x);
		}
		catch (IOException x)
		{
			Assertions.fail(x);
		}
		return result;
	}

	public void deleteBucket(String bucketName)
	{
		var command = DELETE_BUCKET_COMMAND.formatted(bucketName);
		try
		{
			var output = execInContainer(command.split(" "));
			var message = "Failed to delete bucket %s";
			Assertions.assertEquals(0, output.getExitCode(), message.formatted(bucketName));
		}
		catch (InterruptedException x)
		{
			Thread.currentThread().interrupt();
			Assertions.fail(x);
		}
		catch (IOException x)
		{
			Assertions.fail(x);
		}
	}

	public void createBucketPolicy(String bucketName)
	{
		try
		{
			var policy = READ_ONLY_POLICY.getBytes(StandardCharsets.UTF_8);
			copyFileToContainer(Transferable.of(policy), BUCKET_POLICY_FILE);
			var command = PUT_BUCKET_POLICY_COMMAND.formatted(bucketName);
			var output = execInContainer(command.split(SPACE));
			var message = "Failed to create policy for bucket %s";
			Assertions.assertEquals(0, output.getExitCode(), message.formatted(bucketName));
		}
		catch (InterruptedException x)
		{
			Thread.currentThread().interrupt();
			Assertions.fail(x);
		}
		catch (IOException x)
		{
			Assertions.fail(x);
		}
		finally
		{
			deletePolicyFile();
		}
	}

	public Optional<String> bucketPolicy(String bucketName)
	{
		var result = Optional.<String>empty();
		var command = GET_BUCKET_POLICY_COMMAND.formatted(bucketName);
		try
		{
			var output = Optional.of(execInContainer(command.split(SPACE)));
			result = output.filter(item -> item.getExitCode() == 0
				|| item.getStderr().contains("NoSuchBucketPolicy"))
						   .map(ExecResult::getStdout)
						   .filter(Predicate.not(String::isEmpty));
		}
		catch (InterruptedException x)
		{
			Thread.currentThread().interrupt();
			result = Assertions.fail(x);
		}
		catch (IOException x)
		{
			result = Assertions.fail(x);
		}
		return result;
	}

	public void deleteBucketPolicy(String bucketName)
	{
		var command = DELETE_BUCKET_POLICY_COMMAND.formatted(bucketName);
		try
		{
			var output = execInContainer(command.split(SPACE));
			var message = "Failed to delete policy for bucket %s.";
			Assertions.assertEquals(0, output.getExitCode(), message.formatted(bucketName));
		}
		catch (InterruptedException x)
		{
			Thread.currentThread().interrupt();
			Assertions.fail(x);
		}
		catch (IOException x)
		{
			Assertions.fail(x);
		}
	}

	public void createBucketAcl(String bucketName, String acl)
	{
		try
		{
			var command = PUT_BUCKET_ACL_COMMAND.formatted(bucketName, acl);
			var output = execInContainer(command.split(SPACE));
			var message = "Failed to create ACL for bucket %s.";
			Assertions.assertEquals(0, output.getExitCode(), message.formatted(bucketName));
		}
		catch (InterruptedException x)
		{
			Thread.currentThread().interrupt();
			Assertions.fail(x);
		}
		catch (IOException x)
		{
			Assertions.fail(x);
		}
		finally
		{
			deletePolicyFile();
		}
	}

	public void createObject(String bucketName, String key)
	{
		var command = PUT_OBJECT_COMMAND.formatted(bucketName, key);
		try
		{
			var output = execInContainer(command.split(SPACE));
			var message = "Failed to create object %s in bucket %s.";
			Assertions.assertEquals(0, output.getExitCode(), message.formatted(key, bucketName));
		}
		catch (InterruptedException x)
		{
			Thread.currentThread().interrupt();
			Assertions.fail(x);
		}
		catch (IOException x)
		{
			Assertions.fail(x);
		}
	}

	public void createObject(String bucketName, String key, Path file)
	{
		var path = "/tmp/input.txt";
		copyFileToContainer(MountableFile.forHostPath(file), path);
		var command = PUT_OBJECT_WITH_TEXT_COMMAND.formatted(bucketName, key, path);
		try
		{
			var output = execInContainer(command.split(SPACE));
			var message = "Failed to create object %s in bucket %s.";
			Assertions.assertEquals(0, output.getExitCode(), message.formatted(key, bucketName));
		}
		catch (InterruptedException x)
		{
			Thread.currentThread().interrupt();
			Assertions.fail(x);
		}
		catch (IOException x)
		{
			Assertions.fail(x);
		}
	}

	public void createObjectWithChecksum(String bucketName, String key)
	{
		var command = PUT_OBJECT_COMMAND.concat(CHECKSUM_OPTION).formatted(bucketName, key);
		try
		{
			var output = execInContainer(command.split(SPACE));
			var message = "Failed to create object %s with checksum in bucket %s.";
			Assertions.assertEquals(0, output.getExitCode(), message.formatted(key, bucketName));
		}
		catch (InterruptedException x)
		{
			Thread.currentThread().interrupt();
			Assertions.fail(x);
		}
		catch (IOException x)
		{
			Assertions.fail(x);
		}
	}

	public void createObjectWithChecksum(String bucketName, String key, Path file)
	{
		var path = "/tmp/input.txt";
		copyFileToContainer(MountableFile.forHostPath(file), path);
		var command = PUT_OBJECT_WITH_TEXT_COMMAND.concat(CHECKSUM_OPTION)
												  .formatted(bucketName, key, path);
		try
		{
			var output = execInContainer(command.split(SPACE));
			var message = "Failed to create object %s with checksum in bucket %s";
			Assertions.assertEquals(0, output.getExitCode(), message.formatted(key, bucketName));
		}
		catch (InterruptedException x)
		{
			Thread.currentThread().interrupt();
			Assertions.fail(x);
		}
		catch (IOException x)
		{
			Assertions.fail(x);
		}
	}

	public void readObject(String bucketName, String key, Path file)
	{
		var path = "/tmp/output.txt";
		var command = GET_OBJECT_COMMAND.formatted(bucketName, key, path);
		try
		{
			var output = execInContainer(command.split(SPACE));
			var message = "Failed to read object %s in bucket %s";
			Assertions.assertEquals(0, output.getExitCode(), message.formatted(key, bucketName));
			copyFileFromContainer(path,
								  item -> Files.copy(item,
													 file,
													 StandardCopyOption.REPLACE_EXISTING));
		}
		catch (InterruptedException x)
		{
			Thread.currentThread().interrupt();
			Assertions.fail(x);
		}
		catch (IOException x)
		{
			Assertions.fail(x);
		}
	}

	public boolean objectExists(String bucketName, String key)
	{
		boolean result;
		var command = HEAD_OBJECT_COMMAND.formatted(bucketName, key);
		try
		{
			var output = execInContainer(command.split(SPACE));
			result = output.getExitCode() == 0;
		}
		catch (InterruptedException x)
		{
			Thread.currentThread().interrupt();
			result = Assertions.fail(x);
		}
		catch (IOException x)
		{
			result = Assertions.fail(x);
		}
		return result;
	}

	public Instant lastModified(String bucketName, String key)
	{
		Instant result;
		var command = HEAD_OBJECT_COMMAND.concat(LAST_MODIFIED_OPTIONS).formatted(bucketName, key);
		try
		{
			var output = execInContainer("sh", "-c", command);
			var message = "Failed to retrieve the 'LastModified' property from object %s in bucket %s";
			Assertions.assertEquals(0, output.getExitCode(), message.formatted(key, bucketName));
			result = DateTimeFormatter.ofPattern("EEE, dd MMM yyyy HH:mm:ss z", Locale.ENGLISH)
									  .withZone(ZoneOffset.UTC)
									  .parse(output.getStdout().trim(), Instant::from);
		}
		catch (InterruptedException x)
		{
			Thread.currentThread().interrupt();
			result = Assertions.fail(x);
		}
		catch (IOException x)
		{
			result = Assertions.fail(x);
		}
		return result;
	}

	public SequencedMap<String, Long> checksum(String bucketName, String key)
	{
		var result = new LinkedHashMap<String, Long>();
		var command = GET_OBJECT_ATTRIBUTES_COMMAND.formatted(bucketName, key);
		try (var jsonb = JsonbBuilder.create())
		{
			var output = execInContainer("sh", "-c", command);
			var message = "Failed to retrieve the checksum of object %s in bucket %s";
			Assertions.assertEquals(0, output.getExitCode(), message.formatted(key, bucketName));
			var attributes = jsonb.fromJson(output.getStdout(), ObjectAttributes.class);
			Optional.ofNullable(attributes.objectParts())
					.map(ObjectParts::parts)
					.stream()
					.flatMap(List::stream)
					.forEach(item -> result.put(item.checksumSha256(), item.size()));
			result.put(attributes.checksum().checksumSha256(), attributes.objectSize());
		}
		catch (InterruptedException x)
		{
			Thread.currentThread().interrupt();
			Assertions.fail(x);
		}
		catch (Exception x)
		{
			Assertions.fail(x);
		}
		return result;
	}

	public String[] listObjects(String bucketName)
	{
		String[] result;
		var command = LIST_OBJECTS_COMMAND.formatted(bucketName);
		try
		{
			var output = execInContainer(command.split(SPACE));
			var message = "Failed to list objects from bucket %s";
			Assertions.assertEquals(0, output.getExitCode(), message.formatted(bucketName));
			result = output.getStdout().replace("\n", "").split("\t");
		}
		catch (InterruptedException x)
		{
			Thread.currentThread().interrupt();
			result = Assertions.fail(x);
		}
		catch (IOException x)
		{
			result = Assertions.fail(x);
		}
		return result;
	}

	public void deleteObject(String bucketName, String key)
	{
		var command = DELETE_OBJECT_COMMAND.formatted(bucketName, key);
		try
		{
			var output = execInContainer(command.split(SPACE));
			var message = "Failed to delete object %s from bucket %s";
			Assertions.assertEquals(0, output.getExitCode(), message.formatted(key, bucketName));
		}
		catch (InterruptedException x)
		{
			Thread.currentThread().interrupt();
			Assertions.fail(x);
		}
		catch (IOException x)
		{
			Assertions.fail(x);
		}
	}

	private void createCredentials()
	{
		try
		{
			var output = execInContainer("sh", "-c", LIST_USERS_COMMAND);
			var message = "Failed to list users.";
			Assertions.assertEquals(0, output.getExitCode(), message);
			Optional.of(output.getStdout())
					.filter(Predicate.not(String::isBlank))
					.stream()
					.flatMap(item -> Stream.of(item.trim().split("\\s+")))
					.forEach(this::createCredentials);
		}
		catch (InterruptedException x)
		{
			Thread.currentThread().interrupt();
			Assertions.fail(x);
		}
		catch (IOException x)
		{
			Assertions.fail(x);
		}
	}

	private void createCredentials(String user)
	{
		var command = CREATE_ACCESS_KEY_COMMAND.formatted(user);
		try
		{
			var output = execInContainer("sh", "-c", command);
			var message = "Failed to create credentials for user %s";
			Assertions.assertEquals(0, output.getExitCode(), message.formatted(user));
			var result = output.getStdout().trim().split("\\s+");
			var accessKey = accounts.getOrDefault(user, result[0]);
			credentials.put(user, new Credentials(accessKey, result[1]));
		}
		catch (InterruptedException x)
		{
			Thread.currentThread().interrupt();
			Assertions.fail(x);
		}
		catch (IOException x)
		{
			Assertions.fail(x);
		}
	}

	private void createProfiles()
	{
		var content = credentials.entrySet()
								 .stream()
								 .map(item -> createProfile(item.getKey(), item.getValue()))
								 .collect(Collectors.joining("\n"));
		copyFileToContainer(Transferable.of(content.getBytes(StandardCharsets.UTF_8)),
							AWS_CREDENTIALS_FILE);
	}

	private String createProfile(String user, Credentials credentials)
	{
		return PROFILE_TEMPLATE.formatted(user, credentials.accessKey(), credentials.secretKey());
	}

	private void deletePolicyFile()
	{
		try
		{
			var output = execInContainer(DELETE_POLICY_FILE_COMMAND.split(SPACE));
			var message = "Failed to delete temporary policy file.";
			Assertions.assertEquals(0, output.getExitCode(), message);
		}
		catch (InterruptedException x)
		{
			Thread.currentThread().interrupt();
			Assertions.fail(x);
		}
		catch (IOException x)
		{
			Assertions.fail(x);
		}
	}

	private static record Credentials(String accessKey, String secretKey)
	{

	}
}
