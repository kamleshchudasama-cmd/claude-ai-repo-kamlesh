# Step 1 
INTERFACE=$(claude -p 'Read OrderService.java and output a JSON interface definition with all public methods and their signatures')
# Step 2
echo $INTERFACE | claude -p 'Given this interface, write JUnit 5 tests for each method. Use Mockito for dependencies.'