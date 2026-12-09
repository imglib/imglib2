/*-
 * #%L
 * ImgLib2: a general-purpose, multidimensional image processing library.
 * %%
 * Copyright (C) 2009 - 2026 Tobias Pietzsch, Stephan Preibisch, Stephan Saalfeld,
 * John Bogovic, Albert Cardona, Barry DeZonia, Christian Dietz, Jan Funke,
 * Aivar Grislis, Jonathan Hale, Grant Harris, Stefan Helfrich, Mark Hiner,
 * Martin Horn, Steffen Jaensch, Lee Kamentsky, Larry Lindsey, Melissa Linkert,
 * Mark Longair, Brian Northan, Nick Perry, Curtis Rueden, Johannes Schindelin,
 * Jean-Yves Tinevez and Michael Zinsmaier.
 * %%
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are met:
 * 
 * 1. Redistributions of source code must retain the above copyright notice,
 *    this list of conditions and the following disclaimer.
 * 2. Redistributions in binary form must reproduce the above copyright notice,
 *    this list of conditions and the following disclaimer in the documentation
 *    and/or other materials provided with the distribution.
 * 
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS"
 * AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
 * IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE
 * ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT HOLDERS OR CONTRIBUTORS BE
 * LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR
 * CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF
 * SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS
 * INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN
 * CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE)
 * ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF ADVISED OF THE
 * POSSIBILITY OF SUCH DAMAGE.
 * #L%
 */
package net.imglib2.blocks;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.IntConsumer;

import net.imglib2.img.array.ArrayImg;
import net.imglib2.img.basictypeaccess.nio.IntBufferAccess;
import net.imglib2.type.PrimitiveType;
import net.imglib2.type.numeric.integer.IntType;
import net.imglib2.util.Fraction;
import net.imglib2.util.Intervals;
import org.junit.Test;

/**
 * Concurrent copies into or out of the same {@code Buffer} must not interfere.
 * <p>
 * A {@code Buffer}'s position (and limit) is shared state. Copying through it
 * (as in {@code buffer.position( pos ); buffer.get( array, ... )}) from several
 * threads at once, as a {@code threadSafe()} {@link PrimitiveBlocks} or {@link
 * PrimitiveBlockWriter} does when several threads copy different blocks of the
 * same buffer-backed image, makes the threads move each other's position:
 * data is read from or written to the wrong place, or the copy throws.
 * <p>
 * The {@code MemCopy} classes are generated from one template, so {@code int}
 * covers all primitive types.
 */
public class MemCopyBufferConcurrencyTest
{
	private static final int NUM_THREADS = 8;

	private static final int LINE_LENGTH = 61;

	private static final int ITERATIONS = 20_000;

	/**
	 * Run {@code task} for thread indices {@code 0 .. NUM_THREADS-1}
	 * concurrently, and propagate the first exception.
	 */
	private static void runConcurrently( final IntConsumer task ) throws Exception
	{
		final ExecutorService es = Executors.newFixedThreadPool( NUM_THREADS );
		try
		{
			final List< Future< ? > > futures = new ArrayList<>();
			for ( int t = 0; t < NUM_THREADS; ++t )
			{
				final int thread = t;
				futures.add( es.submit( () -> task.accept( thread ) ) );
			}
			for ( final Future< ? > f : futures )
				f.get();
		}
		finally
		{
			es.shutdown();
		}
	}

	private static int value( final int index )
	{
		return index * 7 + 3;
	}

	private static IntBuffer sharedBuffer()
	{
		final IntBuffer buffer = IntBuffer.allocate( NUM_THREADS * LINE_LENGTH );
		for ( int i = 0; i < buffer.capacity(); ++i )
			buffer.put( i, value( i ) );
		return buffer;
	}

	@Test
	public void bufferToArray() throws Exception
	{
		final MemCopy< IntBuffer, int[] > memCopy = MemCopy.BUFFER_TO_ARRAY_INT;
		final IntBuffer src = sharedBuffer();
		runConcurrently( t -> {
			final int[] dest = new int[ LINE_LENGTH ];
			final int[] expected = new int[ LINE_LENGTH ];
			for ( int i = 0; i < LINE_LENGTH; ++i )
				expected[ i ] = value( t * LINE_LENGTH + i );
			for ( int it = 0; it < ITERATIONS; ++it )
			{
				memCopy.copyForward( src, t * LINE_LENGTH, dest, 0, LINE_LENGTH );
				assertArrayEquals( "thread " + t, expected, dest );
			}
		} );
	}

	@Test
	public void arrayToBuffer() throws Exception
	{
		final MemCopy< int[], IntBuffer > memCopy = MemCopy.ARRAY_TO_BUFFER_INT;
		final IntBuffer dest = IntBuffer.allocate( NUM_THREADS * LINE_LENGTH );
		runConcurrently( t -> {
			final int[] src = new int[ LINE_LENGTH ];
			for ( int i = 0; i < LINE_LENGTH; ++i )
				src[ i ] = value( t * LINE_LENGTH + i );
			for ( int it = 0; it < ITERATIONS; ++it )
				memCopy.copyForward( src, 0, dest, t * LINE_LENGTH, LINE_LENGTH );
		} );
		for ( int i = 0; i < dest.capacity(); ++i )
			assertEquals( "index " + i, value( i ), dest.get( i ) );
	}

	@Test
	public void bufferToBuffer() throws Exception
	{
		final MemCopy< IntBuffer, IntBuffer > memCopy = MemCopy.BUFFER_TO_BUFFER_INT;
		final IntBuffer src = sharedBuffer();
		final IntBuffer dest = IntBuffer.allocate( NUM_THREADS * LINE_LENGTH );
		runConcurrently( t -> {
			for ( int it = 0; it < ITERATIONS; ++it )
				memCopy.copyForward( src, t * LINE_LENGTH, dest, t * LINE_LENGTH, LINE_LENGTH );
		} );
		for ( int i = 0; i < dest.capacity(); ++i )
			assertEquals( "index " + i, value( i ), dest.get( i ) );
	}

	/**
	 * A single copy must not leave the buffer's position or limit changed:
	 * other code (e.g., another copy) relies on them.
	 */
	@Test
	public void positionAndLimitUnchanged()
	{
		final IntBuffer a = sharedBuffer();
		final IntBuffer b = IntBuffer.allocate( a.capacity() );
		final int[] array = new int[ LINE_LENGTH ];
		MemCopy.BUFFER_TO_ARRAY_INT.copyForward( a, 5, array, 0, LINE_LENGTH );
		MemCopy.ARRAY_TO_BUFFER_INT.copyForward( array, 0, b, 7, LINE_LENGTH );
		MemCopy.BUFFER_TO_BUFFER_INT.copyForward( a, 3, b, 11, LINE_LENGTH );
		for ( final IntBuffer buffer : new IntBuffer[] { a, b } )
		{
			assertEquals( "position", 0, buffer.position() );
			assertEquals( "limit", buffer.capacity(), buffer.limit() );
		}
	}

	private static final long[] DIMS = { 64, 48, 32 };

	private static final int[] BLOCK_SIZE = { 16, 12, 8 };

	private static ArrayImg< IntType, IntBufferAccess > bufferImg()
	{
		final ArrayImg< IntType, IntBufferAccess > img = new ArrayImg<>( new IntBufferAccess( ( int ) Intervals.numElements( DIMS ) ), DIMS, new Fraction() );
		img.setLinkedType( new IntType( img ) );
		return img;
	}

	/**
	 * Run {@code task( blockMin )} for every block of the {@code DIMS} image
	 * tiled into {@code BLOCK_SIZE} blocks, distributing the blocks over
	 * {@code NUM_THREADS} threads.
	 */
	private static void forEachBlockConcurrently( final java.util.function.Consumer< long[] > task ) throws Exception
	{
		final int[] numBlocks = new int[ DIMS.length ];
		for ( int d = 0; d < DIMS.length; ++d )
			numBlocks[ d ] = ( int ) ( DIMS[ d ] / BLOCK_SIZE[ d ] );
		final int total = ( int ) Intervals.numElements( numBlocks );
		runConcurrently( t -> {
			for ( int b = t; b < total; b += NUM_THREADS )
			{
				final long[] min = new long[ DIMS.length ];
				for ( int d = 0, r = b; d < DIMS.length; ++d )
				{
					min[ d ] = ( long ) ( r % numBlocks[ d ] ) * BLOCK_SIZE[ d ];
					r /= numBlocks[ d ];
				}
				task.accept( min );
			}
		} );
	}

	/**
	 * Expected value of the pixel at {@code pos} in the {@code DIMS} image.
	 */
	private static int pixelValue( final long[] pos )
	{
		return value( ( int ) ( pos[ 0 ] + DIMS[ 0 ] * ( pos[ 1 ] + DIMS[ 1 ] * pos[ 2 ] ) ) );
	}

	private static int[] expectedBlock( final long[] min )
	{
		final int[] block = new int[ ( int ) Intervals.numElements( BLOCK_SIZE ) ];
		final long[] pos = new long[ 3 ];
		for ( int i = 0; i < block.length; ++i )
		{
			for ( int d = 0, r = i; d < 3; ++d )
			{
				pos[ d ] = min[ d ] + r % BLOCK_SIZE[ d ];
				r /= BLOCK_SIZE[ d ];
			}
			block[ i ] = pixelValue( pos );
		}
		return block;
	}

	@Test
	public void primitiveBlocksThreadSafe() throws Exception
	{
		final ArrayImg< IntType, IntBufferAccess > img = bufferImg();
		final IntBufferAccess access = img.update( null );
		for ( int i = 0; i < access.getArrayLength(); ++i )
			access.setValue( i, value( i ) );
		final PrimitiveBlocks< IntType > blocks = PrimitiveBlocks.of( img, PrimitiveBlocks.OnFallback.FAIL ).threadSafe();
		for ( int round = 0; round < 20; ++round )
			forEachBlockConcurrently( min -> {
				final int[] dest = new int[ ( int ) Intervals.numElements( BLOCK_SIZE ) ];
				blocks.copy( min, dest, BLOCK_SIZE );
				assertArrayEquals( expectedBlock( min ), dest );
			} );
	}

	@Test
	public void primitiveBlockWriterThreadSafe() throws Exception
	{
		final PrimitiveType pt = PrimitiveType.INT;
		for ( int round = 0; round < 20; ++round )
		{
			final ArrayImg< IntType, IntBufferAccess > img = bufferImg();
			final PrimitiveBlockWriter< IntType > writer = PrimitiveBlockWriter.of( img, PrimitiveBlocks.OnFallback.FAIL ).threadSafe();
			forEachBlockConcurrently( min -> writer.write( min, expectedBlock( min ), BLOCK_SIZE ) );
			final IntBufferAccess access = img.update( null );
			for ( int i = 0; i < access.getArrayLength(); ++i )
				assertEquals( pt + " index " + i, value( i ), access.getValue( i ) );
		}
	}
}
