package de.gymos.compactpilot;

import org.junit.Test;
import static org.junit.Assert.*;
import java.io.*;
import java.security.MessageDigest;
import java.util.UUID;
import java.nio.file.Files;
import java.util.concurrent.atomic.AtomicBoolean;

public class PilotSafetyTest {
    @Test public void exactImmutableModelAndCases() {
        assertEquals(347251840L,PilotSpec.BYTES); assertEquals(64,PilotSpec.SHA256.length());
        assertNull(PilotSpec.testCase("RIR plus private question")); assertNull(PilotSpec.testCase(null));
        assertEquals(PilotSpec.Case.RIR,PilotSpec.testCase("RIR"));
        assertTrue(PilotSpec.requestId(UUID.randomUUID().toString())); assertFalse(PilotSpec.requestId("invalid"));
        assertTrue(PilotSpec.matches(PilotSpec.Case.RIR,PilotSpec.Case.RIR.canonical));
        assertFalse(PilotSpec.matches(PilotSpec.Case.GREETING,"Hallo [Name]"));
        assertFalse(PilotSpec.matches(PilotSpec.Case.RIR,""));
    }
    @Test public void passCannotBeClaimedByUnprovenOrMalformedWorkerResult() {
        assertTrue(PilotSpec.literalPassProtocol("literal_pass","OUTPUT","NONE",true,false,true));
        assertFalse(PilotSpec.literalPassProtocol("literal_pass","GENERATE","NONE",true,false,true));
        assertFalse(PilotSpec.literalPassProtocol("literal_pass","OUTPUT","NONE",false,false,true));
        assertFalse(PilotSpec.literalPassProtocol("literal_pass","OUTPUT","NONE",true,true,true));
        assertFalse(PilotSpec.literalPassProtocol("literal_pass","OUTPUT","NONE",true,false,false));
    }
    @Test public void exactDigestLengthAndCancellation() throws Exception {
        byte[] fixture="synthetic fixture".getBytes(java.nio.charset.StandardCharsets.UTF_8);StringBuilder hash=new StringBuilder();
        for(byte b:MessageDigest.getInstance("SHA-256").digest(fixture))hash.append(String.format(java.util.Locale.ROOT,"%02x",b&255));
        ByteArrayOutputStream copy=new ByteArrayOutputStream();AtomicBoolean no=new AtomicBoolean(false);
        assertTrue(PilotStorage.verify(new ByteArrayInputStream(fixture),copy,fixture.length,hash.toString(),no));assertArrayEquals(fixture,copy.toByteArray());
        assertFalse(PilotStorage.verify(new ByteArrayInputStream(fixture),null,fixture.length-1,hash.toString(),no));
        assertFalse(PilotStorage.verify(new ByteArrayInputStream(fixture),null,fixture.length+1,hash.toString(),no));
        assertFalse(PilotStorage.verify(new ByteArrayInputStream(fixture),null,fixture.length,"0".repeat(64),no));
        assertFalse(PilotStorage.verify(new ByteArrayInputStream(fixture),null,fixture.length,hash.toString(),new AtomicBoolean(true)));
    }
    @Test public void malformedImportPreservesExistingFixture() throws Exception {
        File temp=Files.createTempDirectory("pilot-fixture").toFile(); File model=PilotStorage.model(temp);
        Files.write(model.toPath(),new byte[]{7,8});
        assertFalse(PilotStorage.importModel(temp,new ByteArrayInputStream(new byte[]{1}),new AtomicBoolean(false)));
        assertArrayEquals(new byte[]{7,8},Files.readAllBytes(model.toPath()));
        Files.delete(model.toPath());Files.delete(PilotStorage.directory(temp).toPath());Files.delete(temp.toPath());
    }
    @Test public void symbolicModelCannotEscapeOwnDirectory() throws Exception {
        File temp=Files.createTempDirectory("pilot-link-fixture").toFile(); File dir=PilotStorage.directory(temp);
        File outside=new File(temp,"external");Files.write(outside.toPath(),new byte[]{9});
        File link=new File(dir,PilotSpec.FILE);Files.createSymbolicLink(link.toPath(),outside.toPath());
        try { PilotStorage.model(temp); fail("symbolic model accepted"); } catch (IOException expected) {}
        assertArrayEquals(new byte[]{9},Files.readAllBytes(outside.toPath()));
        Files.delete(link.toPath());Files.delete(outside.toPath());Files.delete(dir.toPath());Files.delete(temp.toPath());
    }
    @Test public void exactPreflightAndPressureGates() {
        long total=5L<<30, free=3L<<30, sys=100L<<20;
        assertNull(PilotResources.evaluate(true,false,total,free,sys,false,0,false));
        assertEquals("available_ram",PilotResources.evaluate(true,false,total,free-1,sys,false,0,false));
        assertEquals("total_ram",PilotResources.evaluate(true,false,2L<<30,1L<<30,sys,false,0,false));
        assertEquals("unsupported_arch",PilotResources.evaluate(false,false,total,free,sys,false,0,false));
        assertEquals("low_memory",PilotResources.evaluate(true,false,total,free,sys,true,0,false));
        assertEquals("thermal_severe",PilotResources.evaluate(true,false,total,free,sys,false,3,false));
        assertEquals("available_ram",PilotResources.evaluate(true,false,total,(768L<<20)-1,sys,false,0,true));
        assertNull(PilotResources.evaluate(true,false,total,768L<<20,sys,false,0,true));
        assertEquals("resource_unknown",PilotResources.evaluate(true,false,total,-1,sys,false,0,false));
        assertEquals("resource_unknown",PilotResources.evaluate(true,false,total,total+1,sys,false,0,false));
        assertEquals("resource_unknown",PilotResources.evaluate(true,false,total,free,total+1,false,0,false));
    }
}
