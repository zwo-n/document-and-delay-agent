from diagrams import Diagram, Cluster, Edge
from diagrams.aws.general import User
from diagrams.aws.ml import Bedrock, Textract
from diagrams.aws.database import Dynamodb
from diagrams.aws.storage import S3
from diagrams.aws.integration import SQS, SNS, Eventbridge
from diagrams.aws.security import Cognito
from diagrams.aws.management import Cloudwatch
from diagrams.aws.compute import Lambda, ECS

graph_attr = {
    "fontsize": "24",
    "bgcolor": "white",
    "pad": "0.5",
    "splines": "ortho",
    "nodesep": "0.7",
    "ranksep": "1.1",
}

node_attr = {
    "fontsize": "12",
}

with Diagram(
    "8-jo AI Customs Document Review Architecture (Revised)",
    filename="architecture",
    show=False,
    direction="TB",
    graph_attr=graph_attr,
    node_attr=node_attr,
    outformat="png",
):
    user = User("User")

    with Cluster("AWS Cloud"):
        orchestrator = Bedrock("User Interaction\nOrchestrator Agent")

        with Cluster("Document Handling (Process, not Agent)"):
            ocr_process = Lambda("Document/OCR\nProcess")
            textract = Textract("Amazon Textract")
            ddb_docs = Dynamodb("DynamoDB\nOriginal Docs + OCR")
            ocr_process >> textract
            ocr_process >> ddb_docs

        delay = Lambda("Delay Prediction Process\n(rule-based now)")

        with Cluster("Compliance Agent  (Regulation + Validation + Report merged)"):
            compliance = Bedrock("Compliance Agent\nsearch / validate / report")
            kb = Bedrock("Bedrock\nKnowledge Base")
            vector_db = Dynamodb("Regulation\nVector DB")
            s3_fta = S3("S3\nFTA Agreements")
            fm = Bedrock("Bedrock\nFoundation Models")
            ddb_cases = Dynamodb("DynamoDB\nCase Data")

            compliance >> kb
            kb >> vector_db
            kb >> s3_fta
            compliance >> fm
            compliance >> Edge(label="report") >> ddb_cases
            compliance >> Edge(style="dotted") >> ddb_docs

        with Cluster("Batch Container (ECS/Lambda) - nightly scheduled"):
            eventbridge = Eventbridge("EventBridge\nScheduler (Cron)")
            sqs = SQS("SQS\nBatch Queue")
            ecs = ECS("ECS Task")
            sns = SNS("SNS\nCompletion")

            eventbridge >> sqs
            sqs >> Edge(label="pull") >> ecs
            ecs >> Edge(label="invoke") >> compliance
            compliance >> sns

        with Cluster("Platform (reference)"):
            cognito = Cognito("Cognito")
            cloudwatch = Cloudwatch("CloudWatch")

    user >> Edge(label="submit") >> orchestrator
    orchestrator >> Edge(label="result") >> user

    orchestrator >> ocr_process
    orchestrator >> Edge(label="realtime") >> compliance
    orchestrator >> delay
    delay >> ddb_cases

    sns >> Edge(style="dotted", label="notify") >> orchestrator

print("done")
