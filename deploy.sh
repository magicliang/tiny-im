#!/bin/bash

# IM Service Deployment Script
# This script automates the deployment of the IM service to Kubernetes

set -e

# Colors for output
RED='\033[0;31m'
GREEN='\033[0;32m'
YELLOW='\033[1;33m'
BLUE='\033[0;34m'
NC='\033[0m' # No Color

# Configuration
NAMESPACE="im-service"
APP_NAME="im-service"
IMAGE_NAME="im-service"
IMAGE_TAG="latest"
DOCKER_REGISTRY=""

# Functions
log_info() {
    echo -e "${BLUE}[INFO]${NC} $1"
}

log_success() {
    echo -e "${GREEN}[SUCCESS]${NC} $1"
}

log_warning() {
    echo -e "${YELLOW}[WARNING]${NC} $1"
}

log_error() {
    echo -e "${RED}[ERROR]${NC} $1"
}

check_prerequisites() {
    log_info "Checking prerequisites..."
    
    # Check if kubectl is installed
    if ! command -v kubectl &> /dev/null; then
        log_error "kubectl is not installed. Please install kubectl first."
        exit 1
    fi
    
    # Check if docker is installed
    if ! command -v docker &> /dev/null; then
        log_error "Docker is not installed. Please install Docker first."
        exit 1
    fi
    
    # Check if maven is installed
    if ! command -v mvn &> /dev/null; then
        log_error "Maven is not installed. Please install Maven first."
        exit 1
    fi
    
    # Check kubectl connection
    if ! kubectl cluster-info &> /dev/null; then
        log_error "Cannot connect to Kubernetes cluster. Please check your kubeconfig."
        exit 1
    fi
    
    log_success "All prerequisites are met."
}

build_application() {
    log_info "Building application..."
    
    # Clean and build with Maven
    mvn clean package -DskipTests
    
    if [ $? -eq 0 ]; then
        log_success "Application built successfully."
    else
        log_error "Application build failed."
        exit 1
    fi
}

run_tests() {
    log_info "Running tests..."
    
    # Run all tests
    mvn test
    
    if [ $? -eq 0 ]; then
        log_success "All tests passed."
    else
        log_error "Some tests failed."
        exit 1
    fi
}

build_docker_image() {
    log_info "Building Docker image..."
    
    # Build Docker image
    docker build -t ${IMAGE_NAME}:${IMAGE_TAG} .
    
    if [ $? -eq 0 ]; then
        log_success "Docker image built successfully."
    else
        log_error "Docker image build failed."
        exit 1
    fi
    
    # Tag for registry if specified
    if [ ! -z "$DOCKER_REGISTRY" ]; then
        docker tag ${IMAGE_NAME}:${IMAGE_TAG} ${DOCKER_REGISTRY}/${IMAGE_NAME}:${IMAGE_TAG}
        log_info "Image tagged for registry: ${DOCKER_REGISTRY}/${IMAGE_NAME}:${IMAGE_TAG}"
    fi
}

push_docker_image() {
    if [ ! -z "$DOCKER_REGISTRY" ]; then
        log_info "Pushing Docker image to registry..."
        
        docker push ${DOCKER_REGISTRY}/${IMAGE_NAME}:${IMAGE_TAG}
        
        if [ $? -eq 0 ]; then
            log_success "Docker image pushed successfully."
        else
            log_error "Docker image push failed."
            exit 1
        fi
    else
        log_warning "No Docker registry specified. Skipping image push."
    fi
}

create_namespace() {
    log_info "Creating namespace..."
    
    # Check if namespace exists
    if kubectl get namespace ${NAMESPACE} &> /dev/null; then
        log_warning "Namespace ${NAMESPACE} already exists."
    else
        kubectl apply -f k8s/namespace.yaml
        log_success "Namespace ${NAMESPACE} created."
    fi
}

deploy_redis() {
    log_info "Deploying Redis..."
    
    kubectl apply -f k8s/redis-deployment.yaml
    
    # Wait for Redis to be ready
    log_info "Waiting for Redis to be ready..."
    kubectl wait --for=condition=available --timeout=300s deployment/redis-deployment -n ${NAMESPACE}
    
    log_success "Redis deployed successfully."
}

deploy_configmap() {
    log_info "Deploying ConfigMap..."
    
    kubectl apply -f k8s/configmap.yaml
    
    log_success "ConfigMap deployed successfully."
}

deploy_application() {
    log_info "Deploying IM Service..."
    
    # Update image in deployment if registry is specified
    if [ ! -z "$DOCKER_REGISTRY" ]; then
        sed -i.bak "s|image: im-service:latest|image: ${DOCKER_REGISTRY}/${IMAGE_NAME}:${IMAGE_TAG}|g" k8s/im-service-deployment.yaml
    fi
    
    kubectl apply -f k8s/im-service-deployment.yaml
    
    # Wait for deployment to be ready
    log_info "Waiting for IM Service to be ready..."
    kubectl wait --for=condition=available --timeout=600s deployment/im-service-deployment -n ${NAMESPACE}
    
    log_success "IM Service deployed successfully."
    
    # Restore original deployment file if modified
    if [ ! -z "$DOCKER_REGISTRY" ] && [ -f k8s/im-service-deployment.yaml.bak ]; then
        mv k8s/im-service-deployment.yaml.bak k8s/im-service-deployment.yaml
    fi
}

deploy_hpa() {
    log_info "Deploying Horizontal Pod Autoscaler..."
    
    # Check if metrics server is available
    if kubectl get apiservice v1beta1.metrics.k8s.io &> /dev/null; then
        kubectl apply -f k8s/hpa.yaml
        log_success "HPA deployed successfully."
    else
        log_warning "Metrics server not available. Skipping HPA deployment."
    fi
}

verify_deployment() {
    log_info "Verifying deployment..."
    
    # Check pod status
    log_info "Pod status:"
    kubectl get pods -n ${NAMESPACE}
    
    # Check service status
    log_info "Service status:"
    kubectl get services -n ${NAMESPACE}
    
    # Check if all pods are running
    RUNNING_PODS=$(kubectl get pods -n ${NAMESPACE} --field-selector=status.phase=Running --no-headers | wc -l)
    TOTAL_PODS=$(kubectl get pods -n ${NAMESPACE} --no-headers | wc -l)
    
    if [ ${RUNNING_PODS} -eq ${TOTAL_PODS} ]; then
        log_success "All pods are running successfully."
    else
        log_warning "${RUNNING_PODS}/${TOTAL_PODS} pods are running."
    fi
    
    # Get service endpoint
    SERVICE_IP=$(kubectl get service im-service-service -n ${NAMESPACE} -o jsonpath='{.status.loadBalancer.ingress[0].ip}')
    if [ ! -z "$SERVICE_IP" ]; then
        log_success "Service is available at: http://${SERVICE_IP}"
    else
        log_info "Service endpoint:"
        kubectl get service im-service-service -n ${NAMESPACE}
    fi
}

cleanup() {
    log_info "Cleaning up..."
    
    # Remove any temporary files
    if [ -f k8s/im-service-deployment.yaml.bak ]; then
        rm k8s/im-service-deployment.yaml.bak
    fi
}

show_logs() {
    log_info "Recent application logs:"
    kubectl logs -l app=im-service -n ${NAMESPACE} --tail=20
}

show_help() {
    echo "IM Service Deployment Script"
    echo ""
    echo "Usage: $0 [OPTIONS] [COMMAND]"
    echo ""
    echo "Commands:"
    echo "  deploy          Full deployment (default)"
    echo "  build           Build application and Docker image only"
    echo "  test            Run tests only"
    echo "  clean           Clean up deployment"
    echo "  status          Show deployment status"
    echo "  logs            Show application logs"
    echo "  help            Show this help message"
    echo ""
    echo "Options:"
    echo "  --registry      Docker registry URL"
    echo "  --tag           Docker image tag (default: latest)"
    echo "  --skip-tests    Skip running tests"
    echo "  --skip-build    Skip building application"
    echo ""
    echo "Examples:"
    echo "  $0 deploy"
    echo "  $0 --registry docker.io/myuser --tag v1.0.0 deploy"
    echo "  $0 --skip-tests deploy"
    echo "  $0 build"
    echo "  $0 status"
}

# Parse command line arguments
SKIP_TESTS=false
SKIP_BUILD=false
COMMAND="deploy"

while [[ $# -gt 0 ]]; do
    case $1 in
        --registry)
            DOCKER_REGISTRY="$2"
            shift 2
            ;;
        --tag)
            IMAGE_TAG="$2"
            shift 2
            ;;
        --skip-tests)
            SKIP_TESTS=true
            shift
            ;;
        --skip-build)
            SKIP_BUILD=true
            shift
            ;;
        deploy|build|test|clean|status|logs|help)
            COMMAND="$1"
            shift
            ;;
        *)
            log_error "Unknown option: $1"
            show_help
            exit 1
            ;;
    esac
done

# Main execution
case $COMMAND in
    deploy)
        log_info "Starting full deployment..."
        check_prerequisites
        
        if [ "$SKIP_BUILD" = false ]; then
            build_application
            build_docker_image
            push_docker_image
        fi
        
        if [ "$SKIP_TESTS" = false ]; then
            run_tests
        fi
        
        create_namespace
        deploy_configmap
        deploy_redis
        deploy_application
        deploy_hpa
        verify_deployment
        cleanup
        
        log_success "Deployment completed successfully!"
        ;;
    build)
        log_info "Building application and Docker image..."
        check_prerequisites
        build_application
        build_docker_image
        push_docker_image
        log_success "Build completed successfully!"
        ;;
    test)
        log_info "Running tests..."
        run_tests
        log_success "Tests completed successfully!"
        ;;
    clean)
        log_info "Cleaning up deployment..."
        kubectl delete namespace ${NAMESPACE} --ignore-not-found=true
        log_success "Cleanup completed!"
        ;;
    status)
        log_info "Deployment status:"
        kubectl get all -n ${NAMESPACE}
        ;;
    logs)
        show_logs
        ;;
    help)
        show_help
        ;;
    *)
        log_error "Unknown command: $COMMAND"
        show_help
        exit 1
        ;;
esac