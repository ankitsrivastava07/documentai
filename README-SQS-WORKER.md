# Separate DocumentAI SQS Processing Lambda

This worker image is built from the same Maven project but runs the SQS handler, not the HTTP API.
The original `Dockerfile` is unchanged and remains for the existing API Lambda.

## Build and push worker image

Run these commands from the project root (where `Dockerfile.worker` and `pom.xml` are located):

```bash
docker build -f Dockerfile.worker -t documentai-processing:latest .
```

Then tag and push to your ECR repository in `ap-south-1`. Use the account ID and ECR login command from the AWS Console's repository **View push commands** screen; don't guess the account ID or image URI.

## New Lambda configuration

- Name: `documentai-processing`
- Package type: Container image
- Architecture: `x86_64`
- Image: `documentai-processing:latest` from the ECR repository after it has been pushed
- Handler: baked into the worker image as `com.documentai.lambda.DocumentSqsLambdaHandler`
- Configure environment variables used by `application.properties`: `MONGODB_USERNAME`, `MONGODB_PWD`, `JWT_SECRET`, `GEMINI_API_KEY`, `GEMINI_MODEL` (optional), and `SQS_QUEUE_URL` (the worker does not send messages but Spring config requires it)
- Region: `ap-south-1`; S3 bucket is currently configured as `documentai-my-doc-ai`
- Attach an execution role allowing S3 `GetObject` on the document bucket and SQS trigger permissions; ensure MongoDB Atlas network access permits the Lambda connection
- Set timeout high enough for extraction + Gemini (up to 900 seconds) and memory based on document size
- Add the `documentai-processing-queue` SQS trigger with batch size `1` initially

The handler expects JSON `{"documentId":"<id>"}` and also accepts a raw document ID for compatibility. SQS retries failed messages; configure a DLQ and monitor CloudWatch logs before customer launch.

## Important

The worker image has not been built or deployed from this environment. Build it locally and verify Maven/Docker succeeds before pushing to ECR. Do not replace the existing API Lambda image.
